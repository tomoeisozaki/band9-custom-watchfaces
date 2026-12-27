package com.pimentel.band9uploader.health

import android.content.Context
import android.util.Log
import java.io.File

/** Decides which band files to download and turns them into [SampleStore] rows. */
class HealthRepository(context: Context) {
    private val app = context.applicationContext

    init {
        SampleStore.init(app)
    }

    // Today's files keep growing under the same id, so only past files can be skipped.
    fun shouldSkip(id: XiaomiActivityFileId, past: Boolean): Boolean =
        SampleStore.parseFailures(id) >= ActivitySync.MAX_PARSE_FAILURES || (past && SampleStore.isParsed(id))

    fun store(id: XiaomiActivityFileId, data: ByteArray): Boolean {
        saveRaw(id, data)
        val ok = try {
            persist(XiaomiActivityParser.parse(id, data))
        } catch (e: Exception) {
            Log.w(TAG, "Could not store ${ActivitySync.describe(id)}", e)
            false
        }
        if (ok) SampleStore.recordFileParsed(id) else SampleStore.recordFileParseFailure(id)
        return ok
    }

    private fun persist(content: ActivityFileContent?): Boolean {
        when (content) {
            null -> return false
            is ActivityFileContent.DailyDetails -> {
                // The current block is pre-filled with empty minutes up to its end.
                val now = System.currentTimeMillis() / 1000L
                SampleStore.deleteActivityAfter(now)
                SampleStore.upsertActivitySamples(content.samples.filter { it.timestampSec <= now })
            }
            is ActivityFileContent.DailySummary -> SampleStore.upsertDailySummary(content.summary)
            is ActivityFileContent.Sleep -> {
                SampleStore.upsertSleep(content.sessions, content.stages)
                return content.complete
            }
            is ActivityFileContent.ManualSamples -> SampleStore.upsertManualSamples(content.samples)
            is ActivityFileContent.WorkoutSummary -> SampleStore.upsertWorkout(content.fileId, content.fields, content.raw)
            is ActivityFileContent.WorkoutGps -> SampleStore.upsertWorkoutGps(content.fileId, content.points)
            is ActivityFileContent.Empty -> Unit
        }
        return true
    }

    // ponytail: raw copies are never pruned; drop this once the parsers are proven on real data.
    private fun saveRaw(id: XiaomiActivityFileId, data: ByteArray) {
        try {
            val out = id.outputFile(File(app.getExternalFilesDir(null) ?: app.filesDir, "health-raw"))
            out.parentFile?.mkdirs()
            out.writeBytes(data)
        } catch (e: Exception) {
            Log.w(TAG, "Could not save raw file", e)
        }
    }

    private companion object {
        const val TAG = "Band9Health"
    }
}
