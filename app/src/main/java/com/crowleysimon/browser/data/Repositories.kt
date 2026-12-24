package com.crowleysimon.browser.data

import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Read/write surface for visited pages. Interfaces so ViewModels can be tested
 * with fakes; concrete implementations bind DAOs.
 */
interface HistorySource {
    fun recents(limit: Int): Flow<List<HistoryEntity>>
    fun all(): Flow<List<HistoryEntity>>
    fun candidates(query: String): Flow<List<HistoryEntity>>
    suspend fun recordVisit(url: String, title: String)
    suspend fun tryRecordVisit(url: String, title: String): PersistenceOutcome =
        persistenceWrite { recordVisit(url, title) }
    suspend fun tryRemoveVisit(url: String): PersistenceOutcome =
        persistenceWrite { removeVisit(url) }
    suspend fun tryClear(): PersistenceOutcome = persistenceWrite { clear() }

    /**
     * Takes back the visit recorded for [url], for a load that turned out to
     * have failed after it finished. Implementations that can delete override
     * this; the default leaves the visit in place.
     */
    suspend fun removeVisit(url: String) {}

    suspend fun clear()
}

interface BookmarkSource {
    fun observeAll(): Flow<List<BookmarkEntity>>
    fun candidates(query: String): Flow<List<BookmarkEntity>>
    suspend fun save(url: String, title: String)
    suspend fun delete(entity: BookmarkEntity)
    suspend fun findByUrl(url: String): BookmarkEntity?
    suspend fun trySave(url: String, title: String): PersistenceOutcome =
        persistenceWrite { save(url, title) }
    suspend fun tryDelete(entity: BookmarkEntity): PersistenceOutcome =
        persistenceWrite { delete(entity) }
}

class HistoryRepository(
    private val dao: HistoryDao,
    private val clock: Clock,
) : HistorySource {
    override suspend fun recordVisit(url: String, title: String) {
        val existing = dao.all().first().firstOrNull { it.url == url }
        val resolvedTitle = title.ifBlank { existing?.title ?: "" }
        dao.upsert(HistoryEntity(stableIdFor(url), url, resolvedTitle, clock.millis()))
        dao.prune(CAP)
    }

    override suspend fun removeVisit(url: String) = dao.deleteByUrl(url)

    override fun recents(limit: Int): Flow<List<HistoryEntity>> = dao.recent(limit)

    override fun all(): Flow<List<HistoryEntity>> = dao.all()

    override fun candidates(query: String): Flow<List<HistoryEntity>> = dao.candidates(query)

    override suspend fun clear() = dao.clearAll()

    companion object {
        const val CAP = 5_000
        const val DEFAULT_RECENTS = 50
    }
}

class BookmarkRepository(
    private val dao: BookmarkDao,
    private val clock: Clock,
) : BookmarkSource {
    override fun observeAll(): Flow<List<BookmarkEntity>> = dao.observeAll()

    override fun candidates(query: String): Flow<List<BookmarkEntity>> = dao.candidates(query)

    override suspend fun save(url: String, title: String) {
        val existing = dao.findByUrl(url)
        val now = clock.millis()
        if (existing != null) {
            dao.upsert(existing.copy(title = title, updatedAt = now))
        } else {
            dao.upsert(
                BookmarkEntity(
                    id = stableIdFor(url),
                    url = url,
                    title = title,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    override suspend fun delete(entity: BookmarkEntity) = dao.deleteById(entity.id)

    override suspend fun findByUrl(url: String): BookmarkEntity? = dao.findByUrl(url)
}
