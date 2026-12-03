package com.crowleysimon.browser.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HistoryDaoTest {
    private lateinit var db: BrowserDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun upsert_sameUrlBumpsVisitedAt() = runTest {
        db.historyDao().upsert(HistoryEntity("h1", "https://a.com", "A", 100))
        db.historyDao().upsert(HistoryEntity("h1", "https://a.com", "A2", 200))
        val rows = db.historyDao().all().first()
        assertEquals(1, rows.size)
        assertEquals("A2", rows[0].title)
        assertEquals(200, rows[0].visitedAt)
    }

    @Test
    fun recent_returnsNewestFirst() = runTest {
        db.historyDao().upsert(HistoryEntity("h1", "https://a.com", "A", 100))
        db.historyDao().upsert(HistoryEntity("h2", "https://b.com", "B", 200))
        db.historyDao().upsert(HistoryEntity("h3", "https://c.com", "C", 300))
        val rows = db.historyDao().recent(2).first()
        assertEquals(listOf("C", "B"), rows.map { it.title })
    }

    @Test
    fun candidates_filtersBySubstringOnUrlOrTitle() = runTest {
        db.historyDao().upsert(HistoryEntity("h1", "https://news.example.com", "Example News", 300))
        db.historyDao().upsert(HistoryEntity("h2", "https://shop.example.com", "Shopping", 200))
        val rows = db.historyDao().candidates("news").first()
        assertEquals(1, rows.size)
        assertEquals("Example News", rows[0].title)
    }

    @Test
    fun prune_keepsOnlyCapRows() = runTest {
        repeat(6) { i ->
            db.historyDao().upsert(HistoryEntity("h$i", "https://s$i.com", "S$i", i.toLong()))
        }
        db.historyDao().prune(4)
        assertEquals(4, db.historyDao().count())
        val rows = db.historyDao().all().first()
        assertTrue(rows.none { it.title == "S0" || it.title == "S1" })
    }

    @Test
    fun clearAll_emptiesTable() = runTest {
        db.historyDao().upsert(HistoryEntity("h1", "https://a.com", "A", 100))
        db.historyDao().clearAll()
        assertEquals(0, db.historyDao().count())
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BookmarkDaoTest {
    private lateinit var db: BrowserDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun save_sameUrlReplaces() = runTest {
        val id = stableIdFor("https://a.com")
        db.bookmarkDao().upsert(BookmarkEntity(id, "https://a.com", "A", 1, 1))
        db.bookmarkDao().upsert(BookmarkEntity(id, "https://a.com", "A new", 1, 2))
        val rows = db.bookmarkDao().observeAll().first()
        assertEquals(1, rows.size)
        assertEquals("A new", rows[0].title)
    }

    @Test
    fun observeAll_ordersNewestFirst() = runTest {
        db.bookmarkDao().upsert(BookmarkEntity("b1", "https://a.com", "A", 100, 100))
        db.bookmarkDao().upsert(BookmarkEntity("b2", "https://b.com", "B", 200, 200))
        val rows = db.bookmarkDao().observeAll().first()
        assertEquals(listOf("B", "A"), rows.map { it.title })
    }

    @Test
    fun delete_removesRow() = runTest {
        db.bookmarkDao().upsert(BookmarkEntity("b1", "https://a.com", "A", 1, 1))
        val saved = db.bookmarkDao().findByUrl("https://a.com")
        assertNotNull(saved)
        db.bookmarkDao().deleteById(saved!!.id)
        assertNull(db.bookmarkDao().findByUrl("https://a.com"))
    }

    @Test
    fun candidates_filtersByTitleOrUrl() = runTest {
        db.bookmarkDao().upsert(BookmarkEntity("b1", "https://wiki.org", "Wiki", 1, 1))
        db.bookmarkDao().upsert(BookmarkEntity("b2", "https://mail.org", "Mail", 1, 1))
        val rows = db.bookmarkDao().candidates("wiki").first()
        assertEquals(1, rows.size)
        assertEquals("Wiki", rows[0].title)
    }
}
