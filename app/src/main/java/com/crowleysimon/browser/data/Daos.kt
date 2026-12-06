package com.crowleysimon.browser.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Upsert
    suspend fun upsert(entity: HistoryEntity)

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC")
    fun all(): Flow<List<HistoryEntity>>

    @Query(
        """SELECT * FROM history
           WHERE url LIKE '%' || :query || '%' OR title LIKE '%' || :query || '%'
           ORDER BY visitedAt DESC LIMIT 20""",
    )
    fun candidates(query: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): HistoryEntity?

    @Query("DELETE FROM history WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM history")
    suspend fun clearAll()

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visitedAt DESC LIMIT :cap)")
    suspend fun prune(cap: Int)

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int
}

@Dao
interface BookmarkDao {
    @Upsert
    suspend fun upsert(entity: BookmarkEntity)

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query(
        """SELECT * FROM bookmarks
           WHERE url LIKE '%' || :query || '%' OR title LIKE '%' || :query || '%'
           ORDER BY createdAt DESC LIMIT 20""",
    )
    fun candidates(query: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}
