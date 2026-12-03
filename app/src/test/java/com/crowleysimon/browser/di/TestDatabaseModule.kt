package com.crowleysimon.browser.di

import android.content.Context
import androidx.room.Room
import com.crowleysimon.browser.data.BookmarkDao
import com.crowleysimon.browser.data.BookmarkRepository
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryDao
import com.crowleysimon.browser.data.HistoryRepository
import com.crowleysimon.browser.data.HistorySource
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.time.Clock
import javax.inject.Singleton

/**
 * In-memory Room for the flow tests. The DAO, the database and the real
 * `HistoryRepository`/`BookmarkRepository` are untouched: the repositories
 * still read and write through real SQL, so a flow test that asserts on screen
 * text is asserting on what the database actually holds.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BrowserDatabase =
        Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Provides
    fun provideHistoryDao(database: BrowserDatabase): HistoryDao = database.historyDao()

    @Provides
    fun provideBookmarkDao(database: BrowserDatabase): BookmarkDao = database.bookmarkDao()

    // `DatabaseModule` also binds the repositories, and `replaces` drops the
    // whole module, so they are re-bound here — to the real implementations over
    // the real DAOs, not to fakes. Only the storage is swapped.
    @Provides
    @Singleton
    fun provideHistoryRepository(dao: HistoryDao, clock: Clock): HistorySource =
        HistoryRepository(dao, clock)

    @Provides
    @Singleton
    fun provideBookmarkRepository(dao: BookmarkDao, clock: Clock): BookmarkSource =
        BookmarkRepository(dao, clock)
}
