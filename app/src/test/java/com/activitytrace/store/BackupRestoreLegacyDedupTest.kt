package com.activitytrace.store

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.activitytrace.model.CapturedItem
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * A restore must never fail because of legacy rows in the live database.
 *
 * Before the content-hash dedup index existed, ActivityTrace stored duplicate
 * captures. The v10 migration left those historical rows with a NULL
 * `content_hash`; the background backfill worker deliberately skips a row whose
 * computed hash already belongs to another row (unique-index conflict). The
 * restore path used to run an unguarded copy of the same backfill, so on such a
 * database every restore threw SQLiteConstraintException - surfacing as
 * "Import failed" for plaintext backups and, misleadingly, as "The backup
 * contains a database that could not be read" for encrypted ones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class BackupRestoreLegacyDedupTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: ActivityTraceDatabase
    private lateinit var dao: CaptureDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            ActivityTraceDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.captureDao()
    }

    @After
    fun tearDown() {
        db.close()
        File(context.cacheDir, "backup_restore_legacy_test").deleteRecursively()
    }

    private fun duplicateContent(): String = ContentHasher.hash("com.dup", "notification", "same text")

    /** A legacy duplicate: identical content, timestamp differs, hash never backfilled. */
    private suspend fun seedLegacyDuplicatePair() {
        dao.insert(
            CapturedItem(
                text = "same text",
                appPackage = "com.dup",
                contentType = "notification",
                timestamp = 1_000L,
                contentHash = duplicateContent(),
            ),
        )
        dao.insert(
            CapturedItem(
                text = "same text",
                appPackage = "com.dup",
                contentType = "notification",
                timestamp = 2_000L,
                contentHash = null,
            ),
        )
    }

    @Test
    fun `backfill skips a legacy row whose hash already exists`() = runTest {
        seedLegacyDuplicatePair()

        val backfilled = BackupImporter.backfillContentHashes(dao)

        assertEquals(0, backfilled)
        val rows = dao.getAllItems()
        assertEquals(2, rows.size)
        assertEquals(1, rows.count { it.contentHash != null })
        assertEquals(1, rows.count { it.contentHash == null })
    }

    @Test
    fun `plaintext restore succeeds when the live database has legacy duplicates`() = runTest {
        seedLegacyDuplicatePair()
        val backupFile = createBackupDb(listOf("imported item"))

        val imported = BackupImporter.importStreaming(backupFile, dao)

        assertEquals(1, imported)
        assertEquals(3, dao.getAllItems().size)
        assertNotNull(dao.getAllItems().first { it.text == "imported item" }.contentHash)
    }

    @Test
    fun `plaintext restore still deduplicates rows that already carry a hash`() = runTest {
        seedLegacyDuplicatePair()
        val backupFile = createBackupDb(
            texts = listOf("same text"),
            appPackage = "com.dup",
            contentType = "notification",
        )

        val imported = BackupImporter.importStreaming(backupFile, dao)

        // The backup row matches the already-hashed legacy row and is ignored.
        assertEquals(0, imported)
        assertEquals(2, dao.getAllItems().size)
        val legacy = dao.getAllItems().first { it.timestamp == 2_000L }
        assertNull(legacy.contentHash)
    }

    private fun createBackupDb(
        texts: List<String>,
        appPackage: String = "com.backup",
        contentType: String = "text",
    ): File {
        val file = File(context.cacheDir, "backup_restore_legacy_test/backup.sqlite")
        file.parentFile?.mkdirs()
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            database.execSQL(
                """
                CREATE TABLE captured_items (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    text TEXT NOT NULL,
                    app_package TEXT NOT NULL,
                    app_name TEXT,
                    content_type TEXT NOT NULL,
                    category TEXT,
                    timestamp INTEGER NOT NULL,
                    metadata TEXT
                )
                """.trimIndent(),
            )
            texts.forEach { text ->
                database.execSQL(
                    "INSERT INTO captured_items (text, app_package, app_name, content_type, category, timestamp, metadata) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(text, appPackage, "Backup", contentType, null, 5_000L, null),
                )
            }
        }
        return file
    }
}
