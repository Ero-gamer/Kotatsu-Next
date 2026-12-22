package org.koitharu.kotatsu.scrobbling.mangabaka.data

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblerRepository
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblerStorage
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerLibraryEntry
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerManga
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerMangaInfo
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerType
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerUser
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingStatus
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

private const val REDIRECT_URI = "kotatsu://mangabaka-auth"
private const val BASE_WEB_URL = "https://mangabaka.org"
private const val BASE_API_URL = "https://api.mangabaka.org"
private const val OAUTH_URL = "$BASE_WEB_URL/auth/oauth2"
private const val SCOPES = "library.read library.write offline_access openid profile"
private const val PAGE_SIZE = 20
private const val MAX_LIST_PAGES = 20
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

@Singleton
class MangaBakaRepository @Inject constructor(
    @ApplicationContext context: Context,
    @ScrobblerType(ScrobblerService.MANGABAKA) private val okHttp: OkHttpClient,
    @ScrobblerType(ScrobblerService.MANGABAKA) private val storage: ScrobblerStorage,
    private val db: MangaDatabase,
) : ScrobblerRepository {

    private val clientId = context.getString(R.string.mangabaka_clientId)

    @Volatile
    private var codeVerifier: String = generateCodeVerifier()

    override val isAuthorized: Boolean
        get() = storage.accessToken != null

    /** A fresh PKCE verifier is made for every sign-in attempt; its challenge goes into the address. */
    override val oauthUrl: String
        get() {
            val verifier = generateCodeVerifier()
            codeVerifier = verifier
            return "$OAUTH_URL/authorize".toHttpUrl().newBuilder()
                .addQueryParameter("client_id", clientId)
                .addQueryParameter("redirect_uri", REDIRECT_URI)
                .addQueryParameter("response_type", "code")
                .addQueryParameter("scope", SCOPES)
                .addQueryParameter("state", generateRandomState())
                .addQueryParameter("code_challenge", sha256Base64Url(verifier))
                .addQueryParameter("code_challenge_method", "S256")
                .build()
                .toString()
        }

    override val cachedUser: ScrobblerUser?
        get() = storage.user

    override suspend fun authorize(code: String?) {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("redirect_uri", REDIRECT_URI)
        if (code != null) {
            body.add("grant_type", "authorization_code")
            body.add("code", code)
            body.add("code_verifier", codeVerifier)
            body.add("scope", SCOPES)
        } else {
            body.add("grant_type", "refresh_token")
            body.add("refresh_token", checkNotNull(storage.refreshToken))
        }
        val request = Request.Builder()
            .post(body.build())
            .url("$OAUTH_URL/token")
            .build()
        val response = okHttp.newCall(request).await().parseJson()
        storage.accessToken = response.getString("access_token")
        response.getStringOrNull("refresh_token")?.let { storage.refreshToken = it }
    }

    override suspend fun loadUser(): ScrobblerUser {
        var displayName: String? = null
        var avatar: String? = null
        var rawId = ""
        var lookupError: Throwable? = null
        runCatchingCancellable {
            val profileReq = Request.Builder()
                .get()
                .url("$BASE_API_URL/v1/my/profile")
                .build()
            val json = okHttp.newCall(profileReq).await().parseJson()
            val data = json.optJSONObject("data") ?: json
            displayName = extractDisplayName(data)
            avatar = (data.getStringOrNull("avatar") ?: data.getStringOrNull("picture"))?.takeIf { it.isNotBlank() }
            rawId = data.optString("id")
        }.onFailure { lookupError = it }

        // Fallback to OIDC userinfo endpoint if /v1/my/profile didn't include a username
        if (displayName == null) {
            runCatchingCancellable {
                val infoReq = Request.Builder()
                    .get()
                    .url("$OAUTH_URL/userinfo")
                    .build()
                val info = okHttp.newCall(infoReq).await().parseJson()
                displayName = extractDisplayName(info)
                if (avatar == null) {
                    avatar = info.getStringOrNull("picture")?.takeIf { it.isNotBlank() }
                }
                if (rawId.isBlank()) {
                    rawId = info.getStringOrNull("sub").orEmpty()
                }
            }.onFailure { lookupError = it }
        }
        // Nothing came back at all: report it instead of saving a made-up account
        if (displayName == null && rawId.isBlank()) {
            throw lookupError ?: IOException("MangaBaka profile is unavailable")
        }

        val nickname = displayName ?: "MangaBaka User"
        return ScrobblerUser(
            id = rawId.toLongOrNull() ?: rawId.hashCode().toLong(),
            nickname = nickname,
            avatar = avatar,
            service = ScrobblerService.MANGABAKA,
        ).also { storage.user = it }
    }

    /** A rejected write must not be mirrored into the local database. */
    private suspend fun send(request: Request) {
        okHttp.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("MangaBaka request failed: HTTP ${response.code}")
        }
    }

    private fun extractDisplayName(json: JSONObject): String? = listOf("preferred_username", "username", "nickname", "name")
        .firstNotNullOfOrNull { key ->
            json.getStringOrNull(key)?.trim()?.takeIf { it.isNotBlank() }
        }

    override fun logout() {
        storage.clear()
    }

    override suspend fun unregister(mangaId: Long) {
        db.getScrobblingDao().delete(ScrobblerService.MANGABAKA.id, mangaId)
    }

    override suspend fun findManga(query: String, offset: Int): List<ScrobblerManga> = searchWithClient(okHttp, query, offset)

    override suspend fun getMangaInfo(id: Long): ScrobblerMangaInfo {
        val url = "$BASE_API_URL/v1/series/$id"
        val response = okHttp.newCall(Request.Builder().get().url(url).build()).await().parseJson()
        val data = response.optJSONObject("data") ?: response
        return ScrobblerMangaInfo(
            id = data.optLong("id", id),
            name = pickBestTitle(data),
            cover = extractCoverUrl(data).orEmpty(),
            url = data.getStringOrNull("canonical_url") ?: "$BASE_WEB_URL/$id",
            descriptionHtml = data.getStringOrNull("description").orEmpty(),
        )
    }

    override suspend fun createRate(mangaId: Long, scrobblerMangaId: Long) {
        val existingRemote = fetchExistingRate(scrobblerMangaId)
        if (existingRemote != null) {
            saveRateEntity(existingRemote, mangaId, scrobblerMangaId)
            return
        }
        val payload = JSONObject().apply {
            put("state", "reading")
            put("is_private", false)
        }
        val request = Request.Builder()
            .url("$BASE_API_URL/v1/my/library/$scrobblerMangaId")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        send(request)
        db.getScrobblingDao().upsert(
            ScrobblingEntity(
                scrobbler = ScrobblerService.MANGABAKA.id,
                id = scrobblerMangaId.toInt(),
                mangaId = mangaId,
                targetId = scrobblerMangaId,
                status = "reading",
                chapter = 0,
                comment = null,
                rating = 0f,
            ),
        )
    }

    override suspend fun updateRate(rateId: Int, mangaId: Long, chapter: Int) {
        val existing = db.getScrobblingDao().find(ScrobblerService.MANGABAKA.id, mangaId) ?: return
        val payload = JSONObject().apply {
            put("state", existing.status ?: "reading")
            put("is_private", false)
            put("progress_chapter", chapter)
            if (existing.rating > 0f) {
                put("rating", (existing.rating * 100f).roundToInt().coerceIn(0, 100))
            }
        }
        val request = Request.Builder()
            .url("$BASE_API_URL/v1/my/library/${existing.targetId}")
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        send(request)
        db.getScrobblingDao().upsert(existing.copy(chapter = chapter))
    }

    override suspend fun updateRate(rateId: Int, mangaId: Long, rating: Float, status: String?, comment: String?) {
        val existing = db.getScrobblingDao().find(ScrobblerService.MANGABAKA.id, mangaId) ?: return
        val newStatus = status ?: existing.status ?: "reading"
        val scoreInt = rating.roundToInt().coerceIn(0, 100)
        val payload = JSONObject().apply {
            put("state", newStatus)
            put("is_private", false)
            if (existing.chapter > 0) {
                put("progress_chapter", existing.chapter)
            }
            if (scoreInt > 0) {
                put("rating", scoreInt)
            } else {
                put("rating", JSONObject.NULL)
            }
        }
        val request = Request.Builder()
            .url("$BASE_API_URL/v1/my/library/${existing.targetId}")
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        send(request)
        db.getScrobblingDao().upsert(
            existing.copy(
                status = newStatus,
                rating = (scoreInt / 100f).coerceIn(0f, 1f),
                comment = comment ?: existing.comment,
            ),
        )
    }

    override suspend fun fetchUserList(): List<ScrobblerLibraryEntry> {
        val out = ArrayList<ScrobblerLibraryEntry>()
        var page = 1
        while (page <= MAX_LIST_PAGES) {
            // /v1/my/library omits the embedded series object; /v2/my/library returns { entry, lists, series }.
            val url = "$BASE_API_URL/v2/my/library".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", "50")
                .addQueryParameter("schema", "full")
                .build()
            val response = okHttp.newCall(Request.Builder().get().url(url).build()).await().parseJson()
            val data = response.optJSONArray("data") ?: break
            if (data.length() == 0) break
            for (i in 0 until data.length()) {
                val row = data.optJSONObject(i) ?: continue
                val entry = row.optJSONObject("entry") ?: row
                val series = row.optJSONObject("series") ?: row.optJSONObject("Series") ?: row
                val seriesId = series.optLong("id", row.optLong("series_id", 0L))
                if (seriesId <= 0L) continue
                val title = pickBestTitle(series)
                val alts = collectAltTitles(series, title)
                val chapters = entry.optDouble("progress_chapter", 0.0).takeIf { !it.isNaN() }?.toInt() ?: 0
                val score = entry.optDouble("rating", 0.0).takeIf { !it.isNaN() }?.toFloat() ?: 0f
                out.add(
                    ScrobblerLibraryEntry(
                        service = ScrobblerService.MANGABAKA,
                        rateId = seriesId.toInt(),
                        targetId = seriesId,
                        title = title,
                        altTitles = alts,
                        coverUrl = extractCoverUrl(series),
                        status = parseStatus(entry.getStringOrNull("state")),
                        chaptersRead = chapters.coerceAtLeast(0),
                        rating = (score / 100f).coerceIn(0f, 1f),
                        externalUrl = series.getStringOrNull("canonical_url") ?: "$BASE_WEB_URL/$seriesId",
                    ),
                )
            }
            val pagination = response.optJSONObject("pagination")
            if (pagination == null || pagination.isNull("next")) break
            page++
        }
        return out
    }

    private suspend fun fetchExistingRate(seriesId: Long): JSONObject? {
        val url = "$BASE_API_URL/v1/my/library/$seriesId"
        val response = runCatching {
            okHttp.newCall(Request.Builder().get().url(url).build()).await()
        }.getOrNull() ?: return null
        return response.use { res ->
            if (!res.isSuccessful) return@use null
            val body = res.body?.string().orEmpty()
            if (body.isBlank()) null else runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()
        }
    }

    private suspend fun saveRateEntity(data: JSONObject, mangaId: Long, seriesId: Long) {
        val chapter = data.optDouble("progress_chapter", 0.0).takeIf { !it.isNaN() }?.toInt() ?: 0
        val score = data.optDouble("rating", 0.0).takeIf { !it.isNaN() }?.toFloat() ?: 0f
        db.getScrobblingDao().upsert(
            ScrobblingEntity(
                scrobbler = ScrobblerService.MANGABAKA.id,
                id = seriesId.toInt(),
                mangaId = mangaId,
                targetId = seriesId,
                status = data.getStringOrNull("state") ?: "reading",
                chapter = chapter.coerceAtLeast(0),
                comment = null,
                rating = (score / 100f).coerceIn(0f, 1f),
            ),
        )
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateRandomState(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        internal suspend fun searchWithClient(
            okHttp: OkHttpClient,
            query: String,
            offset: Int = 0,
        ): List<ScrobblerManga> {
            val page = (offset / PAGE_SIZE) + 1
            val url = "$BASE_API_URL/v1/series/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", PAGE_SIZE.toString())
                .build()
            val response = okHttp.newCall(Request.Builder().get().url(url).build()).await().parseJson()
            val data = response.optJSONArray("data") ?: return emptyList()
            val out = ArrayList<ScrobblerManga>(data.length())
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                out.add(parseSearchItem(item, query))
            }
            val subOffset = offset % PAGE_SIZE
            return if (subOffset > 0) out.drop(subOffset) else out
        }

        internal fun parseSearchItem(item: JSONObject, query: String): ScrobblerManga {
            val id = item.optLong("id", 0L)
            val name = pickBestTitle(item)
            val displayAlts = collectAltTitles(item, name)
            val allAlts = collectAllMatchTitles(item, name)
            val altJoined = displayAlts.take(2).joinToString(", ").ifBlank { null }
            val rank = item.optJSONObject("popularity")
                ?.optJSONObject("global")
                ?.optInt("current", 0)
                ?: item.optInt("popularity", 0)
            val isMergedStub = !item.isNull("merged_with")
            val popularityScore = when {
                isMergedStub -> 0
                rank > 0 -> (1_000_000 / rank).coerceAtLeast(1)
                else -> 0
            }
            return ScrobblerManga(
                id = id,
                name = name,
                altName = altJoined,
                cover = extractCoverUrl(item),
                url = item.getStringOrNull("canonical_url") ?: "$BASE_WEB_URL/$id",
                isBestMatch = name.equals(query, ignoreCase = true) ||
                    allAlts.any { it.equals(query, ignoreCase = true) },
                extraTitles = allAlts,
                popularity = popularityScore,
            )
        }

        private fun collectAllMatchTitles(item: JSONObject, primary: String): List<String> {
            val seen = LinkedHashSet<String>()
            fun addIfNew(raw: String?) {
                val t = raw?.trim() ?: return
                if (t.isNotEmpty() && !t.equals(primary, ignoreCase = true)) {
                    seen.add(t)
                }
            }
            addIfNew(item.getStringOrNull("romanized_title"))
            addIfNew(item.getStringOrNull("native_title"))
            val titlesArr = item.optJSONArray("titles")
            if (titlesArr != null) {
                for (i in 0 until titlesArr.length()) {
                    addIfNew(titlesArr.optJSONObject(i)?.getStringOrNull("title"))
                }
            }
            val secondary = item.optJSONObject("secondary_titles")
            if (secondary != null) {
                val keys = secondary.keys()
                while (keys.hasNext()) {
                    val arr = secondary.optJSONArray(keys.next()) ?: continue
                    for (i in 0 until arr.length()) {
                        addIfNew(arr.optJSONObject(i)?.getStringOrNull("title"))
                    }
                }
            }
            return seen.toList()
        }

        private fun pickBestTitle(item: JSONObject): String {
            item.getStringOrNull("title")?.takeIf { it.isNotBlank() }?.let { return it }
            val titlesArr = item.optJSONArray("titles")
            if (titlesArr != null) {
                for (lang in TITLE_LANG_PRIORITY) {
                    val match = findTitleForLang(titlesArr, lang)
                    if (match != null) return match
                }
                titlesArr.optJSONObject(0)?.getStringOrNull("title")?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return item.getStringOrNull("romanized_title")
                ?: item.getStringOrNull("native_title")
                ?: "Series #${item.optLong("id")}"
        }

        private fun findTitleForLang(arr: JSONArray, lang: String): String? {
            var fallback: String? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.getStringOrNull("language") != lang) continue
                val t = obj.getStringOrNull("title")?.takeIf { it.isNotBlank() } ?: continue
                val traits = obj.optJSONArray("traits")
                val isDefaultOrOfficial = obj.optBoolean("is_primary", false) ||
                    (
                        traits != null && (0 until traits.length()).any { idx ->
                            val tr = traits.optString(idx)
                            tr == "default" || tr == "official"
                        }
                        )
                if (isDefaultOrOfficial) return t
                if (fallback == null) fallback = t
            }
            return fallback
        }

        private fun collectAltTitles(item: JSONObject, primary: String): List<String> {
            val seen = LinkedHashSet<String>()
            fun addIfNew(raw: String?) {
                val t = raw?.trim() ?: return
                if (t.isNotEmpty() && !t.equals(primary, ignoreCase = true)) {
                    seen.add(t)
                }
            }
            addIfNew(item.getStringOrNull("romanized_title"))
            val titlesArr = item.optJSONArray("titles")
            if (titlesArr != null) {
                for (i in 0 until titlesArr.length()) {
                    val obj = titlesArr.optJSONObject(i) ?: continue
                    val lang = obj.getStringOrNull("language")
                    if (lang in ALLOWED_ALT_LANGS) {
                        addIfNew(obj.getStringOrNull("title"))
                    }
                }
            }
            return seen.toList()
        }

        private fun extractCoverUrl(item: JSONObject): String? {
            val cover = item.optJSONObject("cover") ?: return null
            cover.getStringOrNull("url_template")
                ?.takeIf { it.isNotBlank() }
                ?.let { tpl ->
                    return tpl
                        .replace("{width}", "480")
                        .replace("{format}", "webp")
                }
            return cover.optJSONObject("x250")?.getStringOrNull("x1")
                ?: cover.optJSONObject("x150")?.getStringOrNull("x1")
                ?: cover.optJSONObject("raw")?.getStringOrNull("url")
        }

        private fun parseStatus(raw: String?): ScrobblingStatus? = when (raw?.lowercase()) {
            "plan_to_read", "considering" -> ScrobblingStatus.PLANNED
            "reading" -> ScrobblingStatus.READING
            "rereading" -> ScrobblingStatus.RE_READING
            "completed" -> ScrobblingStatus.COMPLETED
            "paused" -> ScrobblingStatus.ON_HOLD
            "dropped" -> ScrobblingStatus.DROPPED
            else -> null
        }

        private val TITLE_LANG_PRIORITY = listOf("en", "ja-Latn", "ko-Latn", "zh-Latn", "ja", "ko", "zh")
        private val ALLOWED_ALT_LANGS = setOf("en", "ja-Latn", "ko-Latn", "zh-Latn")
    }
}
