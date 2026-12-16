@file:OptIn(org.koitharu.kotatsu.parsers.InternalParsersApi::class)

package org.koitharu.kotatsu.scrobbling.anilist.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.parsers.exception.GraphQLException
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.json.mapJSON
import org.koitharu.kotatsu.parsers.util.parseJson
import org.koitharu.kotatsu.parsers.util.toIntUp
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
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

private const val REDIRECT_URI = "kotatsu://anilist-auth"
private const val BASE_URL = "https://anilist.co/api/v2/"
private const val ENDPOINT = "https://graphql.anilist.co"
private const val MANGA_PAGE_SIZE = 10
private const val REQUEST_QUERY = "query"
private const val REQUEST_MUTATION = "mutation"
private const val KEY_SCORE_FORMAT = "score_format"

@Singleton
class AniListRepository @Inject constructor(
    @ApplicationContext context: Context,
    @ScrobblerType(ScrobblerService.ANILIST) private val okHttp: OkHttpClient,
    @ScrobblerType(ScrobblerService.ANILIST) private val storage: ScrobblerStorage,
    private val db: MangaDatabase,
) : ScrobblerRepository {

    private val clientId = context.getString(R.string.anilist_clientId)
    private val clientSecret = context.getString(R.string.anilist_clientSecret)

    override val oauthUrl: String
        get() = "${BASE_URL}oauth/authorize?client_id=$clientId&" +
            "redirect_uri=${REDIRECT_URI}&response_type=code"

    override val isAuthorized: Boolean
        get() = storage.accessToken != null

    private val shrinkRegex = Regex("\\t+")

    override suspend fun authorize(code: String?) {
        val body = FormBody.Builder()
        body.add("client_id", clientId)
        body.add("client_secret", clientSecret)
        if (code != null) {
            body.add("grant_type", "authorization_code")
            body.add("redirect_uri", REDIRECT_URI)
            body.add("code", code)
        } else {
            body.add("grant_type", "refresh_token")
            body.add("refresh_token", checkNotNull(storage.refreshToken))
        }
        val request = Request.Builder()
            .post(body.build())
            .url("${BASE_URL}oauth/token")
        val response = okHttp.newCall(request.build()).await().parseJson()
        storage.accessToken = response.getString("access_token")
        storage.refreshToken = response.getString("refresh_token")
    }

    override suspend fun loadUser(): ScrobblerUser {
        val response = doRequest(
            REQUEST_QUERY,
            """
			AniChartUser {
				user {
					id
					name
					avatar {
						medium
					}
					mediaListOptions {
						scoreFormat
					}
				}
			}
		""",
        )
        val jo = response.getJSONObject("data").getJSONObject("AniChartUser").getJSONObject("user")
        storage[KEY_SCORE_FORMAT] = jo.getJSONObject("mediaListOptions").getString("scoreFormat")
        return AniListUser(jo).also { storage.user = it }
    }

    override val cachedUser: ScrobblerUser?
        get() {
            return storage.user
        }

    override suspend fun unregister(mangaId: Long) = db.getScrobblingDao().delete(ScrobblerService.ANILIST.id, mangaId)

    override fun logout() {
        storage.clear()
    }

    override suspend fun findManga(query: String, offset: Int): List<ScrobblerManga> {
        val page = (offset / MANGA_PAGE_SIZE.toFloat()).toIntUp() + 1
        val response = doRequest(
            REQUEST_QUERY,
            """
			Page(page: $page, perPage: ${MANGA_PAGE_SIZE}) {
				media(type: MANGA, sort: SEARCH_MATCH, search: ${JSONObject.quote(query)}) {
					id
					title {
						userPreferred
						native
					}
					coverImage {
						medium
					}
					siteUrl
				}
			}
		""",
        )
        val data = response.getJSONObject("data").getJSONObject("Page").getJSONArray("media")
        return data.mapJSON { ScrobblerManga(it, query) }
    }

    override suspend fun createRate(mangaId: Long, scrobblerMangaId: Long) {
        val response = doRequest(
            REQUEST_MUTATION,
            """
				SaveMediaListEntry(mediaId: $scrobblerMangaId) {
					id
					mediaId
					status
					notes
					score
					progress
				}
			""",
        )
        saveRate(response.getJSONObject("data").getJSONObject("SaveMediaListEntry"), mangaId)
    }

    override suspend fun updateRate(rateId: Int, mangaId: Long, chapter: Int) {
        val response = doRequest(
            REQUEST_MUTATION,
            """
				SaveMediaListEntry(id: $rateId, progress: $chapter) {
					id
					mediaId
					status
					notes
					score
					progress
				}
			""",
        )
        saveRate(response.getJSONObject("data").getJSONObject("SaveMediaListEntry"), mangaId)
    }

    override suspend fun updateRate(rateId: Int, mangaId: Long, rating: Float, status: String?, comment: String?) {
        val scoreRaw = (rating * 100f).roundToInt()
        val statusString = status?.let { ", status: $it" }.orEmpty()
        val notesString = comment?.let { ", notes: ${JSONObject.quote(it)}" }.orEmpty()
        val response = doRequest(
            REQUEST_MUTATION,
            """
				SaveMediaListEntry(id: $rateId, scoreRaw: $scoreRaw$statusString$notesString) {
					id
					mediaId
					status
					notes
					score
					progress
				}
			""",
        )
        saveRate(response.getJSONObject("data").getJSONObject("SaveMediaListEntry"), mangaId)
    }

    override suspend fun getMangaInfo(id: Long): ScrobblerMangaInfo {
        val response = doRequest(
            REQUEST_QUERY,
            """
			Media(id: $id) {
				id
				title {
					userPreferred
				}
				coverImage {
					large
				}
				description
				siteUrl
			}
			""",
        )
        return ScrobblerMangaInfo(response.getJSONObject("data").getJSONObject("Media"))
    }

    override suspend fun fetchUserList(): List<ScrobblerLibraryEntry> {
        val userId = (cachedUser ?: loadUser()).id
        val scoreFormat = ScoreFormat.of(storage[KEY_SCORE_FORMAT])
        val json = doRequest(
            REQUEST_QUERY,
            """
            MediaListCollection(userId: $userId, type: MANGA) {
                lists {
                    entries {
                        id
                        mediaId
                        status
                        score
                        progress
                        media {
                            title { userPreferred romaji english native }
                            synonyms
                            coverImage { large medium }
                            siteUrl
                        }
                    }
                }
            }
            """,
        )
        return parseUserList(json, scoreFormat)
    }

    private fun parseUserList(response: JSONObject, scoreFormat: ScoreFormat): List<ScrobblerLibraryEntry> {
        val lists = response.optJSONObject("data")?.optJSONObject("MediaListCollection")?.optJSONArray("lists")
            ?: return emptyList()
        val seen = LinkedHashMap<Long, ScrobblerLibraryEntry>()
        for (i in 0 until lists.length()) {
            val entries = lists.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until entries.length()) {
                val entry = entries.optJSONObject(j) ?: continue
                val mediaId = entry.optLong("mediaId", 0L)
                if (mediaId == 0L || mediaId in seen) continue
                val media = entry.optJSONObject("media") ?: continue
                val titles = media.optJSONObject("title")
                val title = titles?.getStringOrNull("userPreferred")
                    ?: titles?.getStringOrNull("romaji")
                    ?: titles?.getStringOrNull("english")
                    ?: continue
                val alts = buildList {
                    titles?.getStringOrNull("romaji")?.let(::add)
                    titles?.getStringOrNull("english")?.let(::add)
                    titles?.getStringOrNull("native")?.let(::add)
                    val synonyms = media.optJSONArray("synonyms")
                    for (k in 0 until (synonyms?.length() ?: 0)) {
                        synonyms?.optString(k)?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }.filter { it != title }.distinct()
                val cover = media.optJSONObject("coverImage")
                seen[mediaId] = ScrobblerLibraryEntry(
                    service = ScrobblerService.ANILIST,
                    rateId = entry.optInt("id", 0),
                    targetId = mediaId,
                    title = title,
                    altTitles = alts,
                    coverUrl = cover?.getStringOrNull("large") ?: cover?.getStringOrNull("medium"),
                    status = when (entry.getStringOrNull("status")) {
                        "PLANNING" -> ScrobblingStatus.PLANNED
                        "CURRENT" -> ScrobblingStatus.READING
                        "REPEATING" -> ScrobblingStatus.RE_READING
                        "COMPLETED" -> ScrobblingStatus.COMPLETED
                        "PAUSED" -> ScrobblingStatus.ON_HOLD
                        "DROPPED" -> ScrobblingStatus.DROPPED
                        else -> null
                    },
                    chaptersRead = entry.optInt("progress", 0),
                    rating = scoreFormat.normalize(entry.optDouble("score", 0.0).toFloat()),
                    externalUrl = media.getStringOrNull("siteUrl").orEmpty(),
                )
            }
        }
        return seen.values.toList()
    }

    private suspend fun saveRate(json: JSONObject, mangaId: Long) {
        val scoreFormat = ScoreFormat.of(storage[KEY_SCORE_FORMAT])
        val entity = ScrobblingEntity(
            scrobbler = ScrobblerService.ANILIST.id,
            id = json.getInt("id"),
            mangaId = mangaId,
            targetId = json.getLong("mediaId"),
            status = json.getString("status"),
            chapter = json.getInt("progress"),
            comment = json.getStringOrNull("notes"),
            rating = scoreFormat.normalize(json.getDouble("score").toFloat()),
        )
        db.getScrobblingDao().upsert(entity)
    }

    private fun ScrobblerManga(json: JSONObject, sourceTitle: String): ScrobblerManga {
        val title = json.getJSONObject("title")
        return ScrobblerManga(
            id = json.getLong("id"),
            name = title.getString("userPreferred"),
            altName = title.getStringOrNull("native"),
            cover = json.getJSONObject("coverImage").getString("medium"),
            url = json.getString("siteUrl"),
            isBestMatch = sourceTitle.let {
                title.keys().forEach { key ->
                    if (title.getStringOrNull(key)?.equals(it, ignoreCase = true) == true) {
                        return@let true
                    }
                }
                false
            },
        )
    }

    @Suppress("FunctionNaming")
    private fun ScrobblerMangaInfo(json: JSONObject) = ScrobblerMangaInfo(
        id = json.getLong("id"),
        name = json.getJSONObject("title").getString("userPreferred"),
        cover = json.getJSONObject("coverImage").getString("large"),
        url = json.getString("siteUrl"),
        descriptionHtml = json.getString("description"),
    )

    @Suppress("FunctionName")
    private fun AniListUser(json: JSONObject) = ScrobblerUser(
        id = json.getLong("id"),
        nickname = json.getString("name"),
        avatar = json.getJSONObject("avatar").getStringOrNull("medium"),
        service = ScrobblerService.ANILIST,
    )

    private suspend fun doRequest(type: String, payload: String): JSONObject {
        val body = JSONObject()
        body.put("query", "$type { ${payload.shrink()} }")
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = body.toString().toRequestBody(mediaType)
        val request = Request.Builder()
            .post(requestBody)
            .url(ENDPOINT)
        val json = okHttp.newCall(request.build()).await().parseJson()
        json.optJSONArray("errors")?.let {
            if (it.length() != 0) {
                throw GraphQLException(it)
            }
        }
        return json
    }

    private fun String.shrink() = replace(shrinkRegex, " ")
}
