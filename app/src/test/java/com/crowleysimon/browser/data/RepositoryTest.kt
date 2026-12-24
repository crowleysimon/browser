package com.crowleysimon.browser.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositoryTest {
    private lateinit var db: BrowserDatabase
    private lateinit var historyRepo: HistoryRepository
    private lateinit var bookmarkRepo: BookmarkRepository
    private val fixed = Instant.parse("2026-09-20T12:00:00Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        val clock = Clock.fixed(fixed, ZoneId.of("UTC"))
        historyRepo = HistoryRepository(db.historyDao(), clock)
        bookmarkRepo = BookmarkRepository(db.bookmarkDao(), clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun recordVisit_usesStableIdPerUrlAndClockTime() = runTest {
        historyRepo.recordVisit("https://a.com", "A")
        historyRepo.recordVisit("https://a.com", "A2")
        val rows = historyRepo.recents(50).first()
        assertEquals(1, rows.size)
        assertEquals("A2", rows[0].title)
        assertEquals(fixed.toEpochMilli(), rows[0].visitedAt)
        assertEquals(stableIdFor("https://a.com"), rows[0].id)
    }

    @Test
    fun recordVisit_prunesToCap() = runTest {
        repeat(5_001) { i ->
            db.historyDao().upsert(
                HistoryEntity(
                    stableIdFor("https://s$i.com"),
                    "https://s$i.com",
                    "S$i",
                    i.toLong(),
                ),
            )
        }
        historyRepo.recordVisit("https://new.com", "New")
        assertEquals(5_000, historyRepo.recents(6_000).first().size)
    }

    @Test
    fun recordVisit_keepsExistingTitleWhenNewTitleIsBlank() = runTest {
        historyRepo.recordVisit("https://a.com", "A")
        val later = fixed.plusSeconds(60)
        val laterRepo = HistoryRepository(db.historyDao(), Clock.fixed(later, ZoneId.of("UTC")))
        laterRepo.recordVisit("https://a.com", "")
        val rows = historyRepo.recents(50).first()
        assertEquals(1, rows.size)
        assertEquals("A", rows[0].title)
        assertEquals(later.toEpochMilli(), rows[0].visitedAt)
    }

    @Test
    fun bookmarkSave_isIdempotentPerUrl() = runTest {
        bookmarkRepo.save("https://a.com", "A")
        bookmarkRepo.save("https://a.com", "A2")
        val rows = bookmarkRepo.observeAll().first()
        assertEquals(1, rows.size)
        assertEquals("A2", rows[0].title)
        assertTrue(rows[0].updatedAt >= rows[0].createdAt)
        assertFalse(rows.isEmpty())
    }

    @Test
    fun bookmarkReads_areBoundedWithDeterministicOrdering() = runTest {
        repeat(2_005) { i ->
            val id = "b-%04d".format(i)
            db.bookmarkDao().upsert(BookmarkEntity(id, id, id, fixed.toEpochMilli(), fixed.toEpochMilli()))
        }
        val rows = bookmarkRepo.observeAll().first()
        assertEquals(2_000, rows.size)
        assertEquals((0 until 2_000).map { "b-%04d".format(it) }, rows.map { it.id })
    }
}
