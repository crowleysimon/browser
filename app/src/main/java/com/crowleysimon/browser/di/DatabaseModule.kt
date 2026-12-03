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
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): BrowserDatabase =
        Room.databaseBuilder(context, BrowserDatabase::class.java, "browser.db").build()

    @Provides
    fun historyDao(db: BrowserDatabase): HistoryDao = db.historyDao()

    @Provides
    fun bookmarkDao(db: BrowserDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    @Singleton
    fun historyRepository(dao: HistoryDao, clock: Clock): HistorySource =
        HistoryRepository(dao, clock)

    @Provides
    @Singleton
    fun bookmarkRepository(dao: BookmarkDao, clock: Clock): BookmarkSource =
        BookmarkRepository(dao, clock)
}
