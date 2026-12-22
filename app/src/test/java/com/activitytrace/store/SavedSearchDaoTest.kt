package com.activitytrace.store

import androidx.room.Room
import com.activitytrace.model.CapturedItem
import com.activitytrace.model.SavedSearch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class SavedSearchDaoTest {

    private lateinit var db: ActivityTraceDatabase
    private lateinit var dao: SavedSearchDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            ActivityTraceDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.savedSearchDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun search(name: String, query: String, position: Int = 0, pinned: Boolean = false) =
        SavedSearch(
            name = name,
            query = query,
            createdAt = position.toLong(),
            position = position,
            isPinned = pinned,
        )

    @Test
    fun `saved searches are ordered pinned first then by position`() = runTest {
        dao.insert(search("b", "q-b", position = 1))
        dao.insert(search("a", "q-a", position = 0))
        dao.insert(search("pinned", "q-p", position = 5, pinned = true))

        val names = dao.savedSearchesFlow().first().map { it.name }

        assertEquals(listOf("pinned", "a", "b"), names)
    }

    @Test
    fun `pinning updates order without duplicating`() = runTest {
        val id = dao.insert(search("work", "in:slack", position = 0))
        dao.insert(search("other", "other", position = 1))
        val work = dao.getAll().first { it.id == id }

        dao.update(work.copy(isPinned = true))

        assertEquals(2, dao.getAll().size)
        assertEquals("work", dao.savedSearchesFlow().first().first().name)
    }

    @Test
    fun `deleting a saved search never deletes captured items`() = runTest {
        val captureDao = db.captureDao()
        captureDao.insert(
            CapturedItem(
                text = "keep me",
                appPackage = "com.test",
                contentType = "screen",
                timestamp = 1,
            ),
        )
        val saved = search("important", "keep")
        val id = dao.insert(saved)

        dao.delete(saved.copy(id = id))

        assertEquals(0, dao.getAll().size)
        assertEquals(1, captureDao.getAllItems().size)
    }

    @Test
    fun `next position starts at zero and follows the maximum`() = runTest {
        assertEquals(0, dao.nextPosition())

        dao.insert(search("a", "a", position = 0))
        dao.insert(search("b", "b", position = 4))

        assertEquals(5, dao.nextPosition())
    }

    @Test
    fun `clear removes only saved searches`() = runTest {
        dao.insert(search("a", "a"))
        dao.insert(search("b", "b"))

        dao.clear()

        assertEquals(0, dao.getAll().size)
    }
}
