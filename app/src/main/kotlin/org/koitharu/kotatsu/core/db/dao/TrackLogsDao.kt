package org.koitharu.kotatsu.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import org.koitharu.kotatsu.core.db.MangaQueryBuilder
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.TagEntity
import org.koitharu.kotatsu.favourites.data.FavouriteEntity
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.tracker.data.TrackLogEntity
import org.koitharu.kotatsu.tracker.data.TrackLogWithManga

@Dao
abstract class TrackLogsDao : MangaQueryBuilder.ConditionCallback {
    fun observeAll(
        limit: Int,
        filterOptions: Set<ListFilterOption>,
    ): Flow<List<TrackLogWithManga>> = observeAllImpl(
        MangaQueryBuilder("track_logs", this)
            .filters(filterOptions)
            .limit(limit)
            .orderBy("created_at DESC")
            .build(),
    )

    @Query("SELECT COUNT(*) FROM track_logs WHERE unread = 1")
    abstract fun observeUnreadCount(): Flow<Int>

    @Query("DELETE FROM track_logs")
    abstract suspend fun clear()

    @Query("UPDATE track_logs SET unread = 0 WHERE id = :id")
    abstract suspend fun markAsRead(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(entity: TrackLogEntity): Long

    @Query("DELETE FROM track_logs WHERE manga_id NOT IN (SELECT manga_id FROM tracks)")
    abstract suspend fun gc()

    @Query("SELECT * FROM track_logs WHERE manga_id = :mangaId ORDER BY created_at")
    abstract suspend fun findByManga(mangaId: Long): List<TrackLogEntity>

    @Query("SELECT COUNT(*) FROM track_logs WHERE manga_id = :mangaId AND created_at = :createdAt")
    abstract suspend fun countAt(mangaId: Long, createdAt: Long): Int

    @Query("SELECT * FROM track_logs WHERE id = :id")
    abstract suspend fun find(id: Long): TrackLogEntity?

    @Query("DELETE FROM track_logs WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query(
        "DELETE FROM track_logs WHERE id IN (SELECT id FROM track_logs ORDER BY created_at DESC LIMIT 0 OFFSET :size)",
    )
    abstract suspend fun trim(size: Int)

    @Query("SELECT COUNT(*) FROM track_logs")
    abstract suspend fun count(): Int

    @Transaction
    // Also watches what a filter can read, so the filtered list updates when those change
    @RawQuery(observedEntities = [TrackLogEntity::class, MangaEntity::class, MangaTagsEntity::class, TagEntity::class, FavouriteEntity::class])
    protected abstract fun observeAllImpl(query: SupportSQLiteQuery): Flow<List<TrackLogWithManga>>

    override fun getCondition(option: ListFilterOption): String? = when (option) {
        ListFilterOption.Macro.FAVORITE -> "EXISTS(SELECT * FROM favourites WHERE favourites.manga_id = track_logs.manga_id AND favourites.deleted_at = 0)"
        is ListFilterOption.Favorite -> "EXISTS(SELECT * FROM favourites WHERE favourites.manga_id = track_logs.manga_id AND favourites.category_id = ${option.category.id} AND favourites.deleted_at = 0)"
        is ListFilterOption.Tag -> "EXISTS(SELECT * FROM manga_tags WHERE manga_tags.manga_id = track_logs.manga_id AND tag_id = ${option.tagId})"
        ListFilterOption.Macro.NSFW -> "(SELECT nsfw FROM manga WHERE manga.manga_id = track_logs.manga_id) = 1"
        else -> null
    }
}
