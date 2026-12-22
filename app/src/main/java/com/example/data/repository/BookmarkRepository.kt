package com.example.data.repository

import com.example.database.BookmarkDao
import com.example.database.BookmarkEntity
import com.example.domain.model.BrowserBookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookmarkRepository(private val dao: BookmarkDao) {
    val bookmarks: Flow<List<BrowserBookmark>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun addBookmark(title: String, url: String): Long {
        return dao.insert(
            BookmarkEntity(
                title = title.ifBlank { url },
                url = url,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeBookmark(id: Long) = dao.deleteById(id)
}
