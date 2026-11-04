package com.activitytrace.store

import android.database.sqlite.SQLiteConstraintException

/**
 * Assigns content hashes to rows that predate the dedup index.
 *
 * Databases created before schema v10 could contain duplicate captures. The
 * migration left those historical rows with a NULL `content_hash`, so a
 * recomputed hash may already belong to another row and the unique index
 * rejects the UPDATE with [SQLiteConstraintException]. Such rows are
 * deliberately left unresolved instead of deleted: silently dropping user
 * history to satisfy an index is worse than a row that stays undeduplicated.
 *
 * Both the background worker and the restore path use this single
 * implementation, so a legacy duplicate can never make a restore fail.
 */
object ContentHashBackfiller {

    internal const val BATCH_SIZE = 200

    /** Upper bound so a single run cannot scan an unbounded database. */
    internal const val MAX_BATCHES_PER_RUN = 500

    /**
     * Backfills rows whose `content_hash` is NULL, skipping rows whose hash
     * already belongs to another row. The loop stops as soon as a whole batch
     * cannot update a single row, so irreconcilable duplicates cannot make it
     * spin forever (the conflict query always returns the same rows).
     *
     * @return the number of rows that received a hash.
     */
    internal suspend fun backfill(dao: CaptureDao): Int {
        var backfilled = 0
        var batches = 0
        while (batches < MAX_BATCHES_PER_RUN) {
            val batch = dao.getNullHashBatch(BATCH_SIZE)
            if (batch.isEmpty()) break
            var updatedInBatch = 0
            for (row in batch) {
                val hash = ContentHasher.hash(row.appPackage, row.contentType, row.text)
                updatedInBatch += try {
                    dao.setContentHash(row.id, hash)
                } catch (_: SQLiteConstraintException) {
                    0
                }
            }
            backfilled += updatedInBatch
            if (updatedInBatch == 0) break
            batches++
        }
        return backfilled
    }
}
