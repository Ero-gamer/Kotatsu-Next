package org.koitharu.kotatsu.tracker.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import org.koitharu.kotatsu.core.db.MangaQueryBuilder
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.MangaWithTags
import org.koitharu.kotatsu.favourites.data.FavouriteEntity
import org.koitharu.kotatsu.list.domain.ListFilterOption

@Dao
abstract class TracksDao : MangaQueryBuilder.ConditionCallback {
    @Transaction
    @Query(
        """
		SELECT * FROM tracks
		WHERE last_check_time = 0
			OR last_check_time <= :staleCheckTime
			OR last_chapter_date = 0
			OR last_chapter_date >= :minActivityTime
			OR EXISTS(
				SELECT 1 FROM history
				WHERE history.manga_id = tracks.manga_id
					AND history.deleted_at = 0
					AND history.updated_at >= :minActivityTime
			)
			OR EXISTS(
				SELECT 1 FROM favourites
				WHERE favourites.manga_id = tracks.manga_id
					AND favourites.deleted_at = 0
					AND favourites.created_at >= :minActivityTime
			)
		ORDER BY last_check_time ASC
		LIMIT :limit OFFSET :offset
		""",
    )
    abstract suspend fun findAll(
        offset: Int,
        limit: Int,
        minActivityTime: Long,
        staleCheckTime: Long,
    ): List<TrackWithManga>

    @Transaction
    @Query("SELECT * FROM tracks ORDER BY last_check_time DESC")
    abstract fun observeAll(): Flow<List<TrackWithManga>>

    @Query("SELECT manga_id FROM tracks")
    abstract suspend fun findAllIds(): LongArray

    @Query("SELECT * FROM tracks WHERE manga_id = :mangaId")
    abstract suspend fun find(mangaId: Long): TrackEntity?

    @Query("SELECT IFNULL(chapters_new,0) FROM tracks WHERE manga_id = :mangaId")
    abstract suspend fun findNewChapters(mangaId: Long): Int

    @Query("SELECT COUNT(*) FROM tracks")
    abstract suspend fun getTracksCount(): Int

    @Query("SELECT IFNULL(chapters_new, 0) FROM tracks WHERE manga_id = :mangaId")
    abstract fun observeNewChapters(mangaId: Long): Flow<Int>

    @Query("SELECT IFNULL(SUM(chapters_new), 0) FROM tracks")
    abstract fun observeNewChaptersSum(): Flow<Int>

    /**
     * Changes whenever the new-chapter counts change, also when they only move between titles (the plain sum
     * stays the same then). A weight per title keeps it from firing on unrelated track updates.
     */
    @Query("SELECT IFNULL(SUM(chapters_new * (ABS(manga_id % 9973) + 1)), 0) FROM tracks")
    abstract fun observeNewChaptersSignature(): Flow<Long>

    @Transaction
    @Query("SELECT * FROM tracks WHERE chapters_new > 0 ORDER BY last_chapter_date DESC")
    abstract fun observeUpdatedManga(): Flow<List<MangaWithTrack>>

    fun observeUpdatedManga(
        limit: Int,
        filterOptions: Set<ListFilterOption>,
    ): Flow<List<MangaWithTrack>> = observeMangaImpl(
        MangaQueryBuilder("tracks", this)
            .where("chapters_new > 0")
            .filters(filterOptions)
            .limit(limit)
            .orderBy("last_chapter_date DESC")
            .build(),
    )

    @Query("DELETE FROM tracks")
    abstract suspend fun clear()

    @Query(
        "UPDATE tracks SET chapters_new = 0, last_chapter_id = COALESCE(" +
            "(SELECT chapter_id FROM history WHERE history.manga_id = tracks.manga_id AND history.deleted_at = 0), 0)",
    )
    abstract suspend fun clearCounters()

    @Query("UPDATE tracks SET chapters_new = 0 WHERE manga_id = :mangaId")
    abstract suspend fun clearCounter(mangaId: Long)

    @Query(
        "UPDATE tracks SET chapters_new = 0 WHERE chapters_new > 0 AND last_chapter_date > 0 AND last_chapter_date < :minChapterDate",
    )
    abstract suspend fun clearStaleCounters(minChapterDate: Long)

    @Query("DELETE FROM tracks WHERE manga_id = :mangaId")
    abstract suspend fun delete(mangaId: Long)

    @Query(
        "DELETE FROM tracks WHERE manga_id NOT IN (SELECT manga_id FROM history WHERE history.deleted_at = 0 UNION SELECT manga_id FROM favourites WHERE favourites.deleted_at = 0 AND category_id IN (SELECT category_id FROM favourite_categories WHERE favourite_categories.deleted_at = 0 AND track = 1))",
    )
    abstract suspend fun gc()

    @Upsert
    abstract suspend fun upsert(entity: TrackEntity)

    @Transaction
    @Query(
        "SELECT * FROM manga JOIN tracks ON tracks.manga_id = manga.manga_id ORDER BY manga.manga_id LIMIT :limit OFFSET :offset",
    )
    protected abstract suspend fun findAllWithManga(offset: Int, limit: Int): Map<MangaWithTags, List<TrackEntity>>

    fun dump(): Flow<Pair<MangaWithTags, TrackEntity>> = flow {
        val window = 10
        var offset = 0
        while (currentCoroutineContext().isActive) {
            val list = findAllWithManga(offset, window)
            if (list.isEmpty()) {
                break
            }
            offset += window
            list.forEach { (manga, tracks) -> tracks.forEach { emit(manga to it) } }
        }
    }

    @Transaction
    // Also watches what a filter can read (favourites, tags, nsfw flag), so the list updates when those change
    @RawQuery(observedEntities = [TrackEntity::class, MangaEntity::class, MangaTagsEntity::class, FavouriteEntity::class])
    protected abstract fun observeMangaImpl(query: SupportSQLiteQuery): Flow<List<MangaWithTrack>>

    override fun getCondition(option: ListFilterOption): String? = when (option) {
        ListFilterOption.Macro.FAVORITE -> "EXISTS(SELECT * FROM favourites WHERE favourites.manga_id = tracks.manga_id AND favourites.deleted_at = 0)"
        is ListFilterOption.Favorite -> "EXISTS(SELECT * FROM favourites WHERE favourites.manga_id = tracks.manga_id AND favourites.category_id = ${option.category.id} AND favourites.deleted_at = 0)"
        is ListFilterOption.Tag -> "EXISTS(SELECT * FROM manga_tags WHERE manga_tags.manga_id = tracks.manga_id AND tag_id = ${option.tagId})"
        ListFilterOption.Macro.NSFW -> "(SELECT nsfw FROM manga WHERE manga.manga_id = tracks.manga_id) = 1"
        else -> null
    }
}
