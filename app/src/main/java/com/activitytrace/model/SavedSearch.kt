package com.activitytrace.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A user-named, reusable search query. Saved searches are local metadata only:
 * deleting one never touches captured items.
 */
@Entity(tableName = "saved_searches")
data class SavedSearch(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val query: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    val position: Int = 0,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean = false,
) {
    companion object {
        const val MAX_NAME_LENGTH = 100
        const val MAX_QUERY_LENGTH = 512
    }
}
