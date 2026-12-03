package com.crowleysimon.browser.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One visited page. Upserted by stable per-url id; pruned to a cap on insert. */
@Entity(tableName = "history", indices = [Index("url"), Index("visitedAt")])
data class HistoryEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val visitedAt: Long,
)

/** A saved page. url is unique — saving twice replaces. */
@Entity(tableName = "bookmarks", indices = [Index(value = ["url"], unique = true)])
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)
