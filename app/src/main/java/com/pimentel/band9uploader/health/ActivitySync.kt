/*  Copyright (C) 2023-2024 José Rebelo, Yoran Vulker                         (Gadgetbridge)
 *  Copyright (C) 2026 kidneyweakx                                            (Kodō)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Request order, timeouts and retry limit follow Kodō's ActivitySync.kt, which
 * translates Gadgetbridge's XiaomiHealthService / XiaomiActivityFileFetcher.
 * Rewritten as a callback state machine on the BLE thread.
 */
package com.pimentel.band9uploader.health

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.PriorityQueue

/**
 * Downloads the band's recorded health files one at a time.
 *
 * Files are never acknowledged, so the band keeps them for Mi Fitness or a later parser.
 * Every method must be called on the same thread.
 */
class ActivitySync(private val io: Io) {

    interface Io {
        fun requestTodayList()
        fun requestPastList()
        fun requestFile(id: XiaomiActivityFileId)

        /** Replaces any earlier timer; null cancels it. */
        fun setTimer(delayMs: Long?)

        /** True when a file from the past list is already stored or has failed too often. */
        fun shouldSkip(id: XiaomiActivityFileId, past: Boolean): Boolean

        /** Stores the file. False when it could not be parsed or saved. */
        fun store(id: XiaomiActivityFileId, data: ByteArray): Boolean
        fun onProgress(done: Int, total: Int)
        fun onFinished(result: Result)
        fun log(message: String)
    }

    data class Result(val listed: Int, val stored: Int, val skipped: Int, val failed: List<XiaomiActivityFileId>)

    private enum class Phase { IDLE, LIST_TODAY, LIST_PAST, FILE }

    private var phase = Phase.IDLE
    private val queue = PriorityQueue<XiaomiActivityFileId>()
    private val seen = HashSet<XiaomiActivityFileId>()
    private val failed = ArrayList<XiaomiActivityFileId>()
    private val assembler = XiaomiActivityFileFetcher()
    private var current: XiaomiActivityFileId? = null
    private var stored = 0
    private var skipped = 0

    val isRunning: Boolean get() = phase != Phase.IDLE

    fun start(): Boolean {
        if (isRunning) return false
        queue.clear(); seen.clear(); failed.clear()
        stored = 0; skipped = 0
        phase = Phase.LIST_TODAY
        io.setTimer(LIST_TIMEOUT_MS)
        io.requestTodayList()
        return true
    }

    fun cancel() {
        if (isRunning) finish()
    }

    fun onFileIds(past: Boolean, bytes: ByteArray) {
        if (phase != (if (past) Phase.LIST_PAST else Phase.LIST_TODAY)) return
        if (bytes.size % 7 != 0) {
            io.log("Health sync: bad file list (${bytes.size} bytes)")
        } else {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            while (buf.remaining() >= 7) {
                val id = XiaomiActivityFileId.from(buf)
                if (id.timestamp.time == 0L && id.version == 0) continue
                if (!seen.add(id)) continue
                if (io.shouldSkip(id, past)) skipped++ else queue.add(id)
            }
        }
        listDone(past)
    }

    private fun listDone(past: Boolean) {
        if (past) {
            nextFile()
        } else {
            phase = Phase.LIST_PAST
            io.setTimer(LIST_TIMEOUT_MS)
            io.requestPastList()
        }
    }

    fun onChunk(chunk: ByteArray) {
        val id = current ?: return
        if (phase != Phase.FILE) return
        when (val r = assembler.assemble(chunk)) {
            is XiaomiActivityFileFetcher.ChunkResult.Partial -> io.setTimer(CHUNK_TIMEOUT_MS)
            is XiaomiActivityFileFetcher.ChunkResult.Invalid -> fileDone(id, false, r.reason)
            is XiaomiActivityFileFetcher.ChunkResult.Complete ->
                // A late reply to an earlier, timed-out request must not count as this file.
                if (r.fileId == id) fileDone(id, io.store(id, r.data), "could not parse")
        }
    }

    fun onTimer() {
        when (phase) {
            Phase.IDLE -> Unit
            Phase.LIST_TODAY -> { io.log("Health sync: no reply to today's list"); listDone(false) }
            Phase.LIST_PAST -> { io.log("Health sync: no reply to the past list"); listDone(true) }
            Phase.FILE -> current?.let { fileDone(it, false, "timed out") }
        }
    }

    private fun fileDone(id: XiaomiActivityFileId, ok: Boolean, why: String) {
        if (ok) stored++ else {
            failed += id
            io.log("Health sync: ${describe(id)} $why")
        }
        nextFile()
    }

    private fun nextFile() {
        assembler.reset()
        val id = queue.poll() ?: return finish()
        phase = Phase.FILE
        current = id
        val done = stored + failed.size
        io.onProgress(done, done + queue.size + 1)
        io.setTimer(CHUNK_TIMEOUT_MS)
        io.requestFile(id)
    }

    private fun finish() {
        io.setTimer(null)
        phase = Phase.IDLE
        current = null
        queue.clear()
        io.onFinished(Result(seen.size, stored, skipped, failed.toList()))
    }

    companion object {
        const val LIST_TIMEOUT_MS = 10_000L
        const val CHUNK_TIMEOUT_MS = 5_000L
        const val MAX_PARSE_FAILURES = 3

        fun describe(id: XiaomiActivityFileId): String =
            "%tF %<tR type=%d sub=%d detail=%d v%d".format(id.timestamp, id.typeCode, id.subtypeCode, id.detailTypeCode, id.version)
    }
}
