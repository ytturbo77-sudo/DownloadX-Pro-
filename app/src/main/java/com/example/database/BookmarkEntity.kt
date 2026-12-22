package com.example.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.BrowserBookmark

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toDomain(): BrowserBookmark = BrowserBookmark(
        id = id,
        title = title,
        url = url,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(bookmark: BrowserBookmark): BookmarkEntity = BookmarkEntity(
            id = bookmark.id,
            title = bookmark.title,
            url = bookmark.url,
            createdAt = bookmark.createdAt
        )
    }
}
