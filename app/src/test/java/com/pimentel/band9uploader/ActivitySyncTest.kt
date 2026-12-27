package com.pimentel.band9uploader

import com.pimentel.band9uploader.health.ActivitySync
import com.pimentel.band9uploader.health.NOT_MEASURED
import com.pimentel.band9uploader.health.ActivityFileContent
import com.pimentel.band9uploader.health.XiaomiActivityFileId
import com.pimentel.band9uploader.health.XiaomiActivityParser
import com.pimentel.band9uploader.protocol.XiaomiProto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date
import java.util.zip.CRC32

class ActivitySyncTest {
    private class FakeIo : ActivitySync.Io {
        val calls = ArrayList<String>()
        val requested = ArrayList<XiaomiActivityFileId>()
        val stored = ArrayList<XiaomiActivityFileId>()
        val alreadyStored = HashSet<XiaomiActivityFileId>()
        var result: ActivitySync.Result? = null
        var activeTimer: Long? = null
        override fun requestTodayList() { calls += "today" }
        override fun requestPastList() { calls += "past" }
        override fun requestFile(id: XiaomiActivityFileId) { requested += id }
        override fun setTimer(delayMs: Long?) { activeTimer = delayMs }
        override fun shouldSkip(id: XiaomiActivityFileId, past: Boolean) = past && id in alreadyStored
        override fun store(id: XiaomiActivityFileId, data: ByteArray) = stored.add(id)
        override fun onProgress(done: Int, total: Int) = Unit
        override fun onFinished(result: ActivitySync.Result) { this.result = result }
        override fun log(message: String) = Unit
    }

    private fun id(ts: Long, detail: Int = 0, version: Int = 3) = XiaomiActivityFileId(Date(ts * 1000), 32, 0, 0, detail, version)

    private fun file(id: XiaomiActivityFileId, body: ByteArray): ByteArray {
        val raw = id.toBytes() + byteArrayOf(0) + body
        val crc = CRC32().apply { update(raw) }.value.toInt()
        return raw + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc).array()
    }

    private fun chunks(data: ByteArray, size: Int): List<ByteArray> {
        val parts = data.toList().chunked(size)
        return parts.mapIndexed { i, p -> byteArrayOf(parts.size.toByte(), 0, (i + 1).toByte(), 0) + p.toByteArray() }
    }

    @Test
    fun downloadsEveryListedFileOnceAndSurvivesTimeoutsAndLateReplies() {
        val io = FakeIo()
        val sync = ActivitySync(io)
        val a = id(1_000_000)
        val b = id(2_000_000)
        val c = id(3_000_000)
        val old = id(500_000)
        io.alreadyStored += old

        assertTrue(sync.start())
        assertFalse("second start while running", sync.start())
        sync.onFileIds(false, c.toBytes())
        assertEquals(listOf("today", "past"), io.calls)
        sync.onFileIds(true, a.toBytes() + b.toBytes() + c.toBytes() + old.toBytes())
        assertEquals(listOf(a), io.requested)

        chunks(file(a, ByteArray(40)), 16).forEach(sync::onChunk)
        assertEquals(listOf(a), io.stored)
        assertEquals(b, io.requested.last())

        sync.onTimer() // b never answers
        assertEquals(c, io.requested.last())
        chunks(file(b, ByteArray(40)), 16).forEach(sync::onChunk) // late reply for b
        assertEquals(listOf(a), io.stored)
        chunks(file(c, ByteArray(40)), 16).forEach(sync::onChunk)

        assertEquals(listOf(a, c), io.stored)
        assertEquals(ActivitySync.Result(4, 2, 1, listOf(b)), io.result)
        assertFalse(sync.isRunning)
        assertNull(io.activeTimer)
    }

    @Test
    fun rejectsCorruptFile() {
        val io = FakeIo()
        val sync = ActivitySync(io)
        val a = id(1_000_000)
        sync.start()
        sync.onFileIds(false, ByteArray(0))
        sync.onFileIds(true, a.toBytes())
        val data = file(a, ByteArray(40)).also { it[20] = 9 }
        chunks(data, 16).forEach(sync::onChunk)
        assertTrue(io.stored.isEmpty())
        assertEquals(listOf(a), io.result!!.failed)
    }

    @Test
    fun parsesMinuteSamples() {
        // Header nibbles, one per group: steps(third), absent, absent, absent, HR(first), then absent.
        val header = byteArrayOf(0x90.toByte(), 0x00, 0xC0.toByte(), 0x00, 0x00)
        val body = header + byteArrayOf(25, 0, 72) + byteArrayOf(0, 0, 80)
        val id = id(1_000_020)
        val parsed = XiaomiActivityParser.parse(id, file(id, body)) as ActivityFileContent.DailyDetails
        assertEquals(listOf(25, 0), parsed.samples.map { it.steps })
        assertEquals(listOf(72, 80), parsed.samples.map { it.heartRate })
        assertEquals(listOf(1_000_020L, 1_000_080L), parsed.samples.map { it.timestampSec })
        assertEquals(NOT_MEASURED, parsed.samples[0].spo2)
    }

    @Test
    fun unrecordedBlockHasNoSamples() {
        val id = id(1_000_020)
        val body = byteArrayOf(0xBE.toByte(), 0xEC.toByte(), 0xC0.toByte(), 0xFC.toByte(), 0xC0.toByte()) + ByteArray(2880)
        assertEquals(ActivityFileContent.DailyDetails(id, emptyList()), XiaomiActivityParser.parse(id, file(id, body)))
    }

    @Test
    fun parsesRealBand9ActiveRowLayout() {
        val id = id(1_000_020)
        val header = byteArrayOf(0xBE.toByte(), 0xEC.toByte(), 0xC0.toByte(), 0xFC.toByte(), 0xC0.toByte())
        val row = byteArrayOf(12, 0x40, 2, 0, 9, 0, 83, 0, 0x90.toByte(), 99, 0, 0)
        val s = (XiaomiActivityParser.parse(id, file(id, header + row + row)) as ActivityFileContent.DailyDetails).samples
        assertEquals(2, s.size)
        assertEquals(listOf(12, 2, 900, 83, 99), s[1].run { listOf(steps, activeCalories, distanceCm, heartRate, spo2) })
    }

    @Test
    fun activityMessagesMatchGadgetbridgeSchema() {
        assertArrayEquals(byteArrayOf(8, 8, 16, 1, 82, 4, 42, 2, 8, 0), XiaomiProto.buildActivityListToday())
        val fileId = id(1_000_000).toBytes()
        val request = XiaomiProto.buildActivityFileRequest(fileId)
        assertArrayEquals(byteArrayOf(8, 8, 16, 3, 82, 9, 18, 7) + fileId, request)
        assertNull("a file request is not a list", XiaomiProto.parseActivityFileIds(request))
        val list = request.copyOf().also { it[3] = 2 }
        val (past, ids) = XiaomiProto.parseActivityFileIds(list)!!
        assertTrue(past)
        assertArrayEquals(fileId, ids)
    }
}
