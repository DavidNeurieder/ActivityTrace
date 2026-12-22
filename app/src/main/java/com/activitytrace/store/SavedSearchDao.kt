package com.activitytrace.store

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.activitytrace.model.SavedSearch
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedSearchDao {

    @Query("SELECT * FROM saved_searches ORDER BY is_pinned DESC, position ASC, created_at DESC")
    fun savedSearchesFlow(): Flow<List<SavedSearch>>

    @Query("SELECT * FROM saved_searches ORDER BY is_pinned DESC, position ASC, created_at DESC")
    suspend fun getAll(): List<SavedSearch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(search: SavedSearch): Long

    @Update
    suspend fun update(search: SavedSearch)

    @Delete
    suspend fun delete(search: SavedSearch)

    @Query("DELETE FROM saved_searches")
    suspend fun clear()

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM saved_searches")
    suspend fun nextPosition(): Int
}
