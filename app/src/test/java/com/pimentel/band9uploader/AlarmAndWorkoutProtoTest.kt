package com.pimentel.band9uploader

import com.pimentel.band9uploader.health.WorkoutGpsPoint
import com.pimentel.band9uploader.health.Workouts
import com.pimentel.band9uploader.protocol.XiaomiProto
import com.pimentel.band9uploader.protocol.XiaomiProto.IncomingCommand
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmAndWorkoutProtoTest {
    private fun field(data: ByteArray, vararg path: Int): XiaomiProto.Field {
        var bytes = data
        var out: XiaomiProto.Field? = null
        for (n in path) {
            out = XiaomiProto.parseFields(bytes).first { it.number == n }
            bytes = out.bytes ?: ByteArray(0)
        }
        return out!!
    }

    @Test
    fun smartFlagIsSentAndKeptOnUpdate() {
        assertEquals(1, field(XiaomiProto.buildAddAlarm(7, 0, 0, 0, true, "", smart = true), 19, 2, 7).varint)
        assertEquals(2, field(XiaomiProto.buildAddAlarm(7, 0, 0, 0, true, ""), 19, 2, 7).varint)
        val alarm = XiaomiProto.BandAlarm(1, 7, 0, 0, 0, true, "", smart = 1)
        assertEquals(1, field(XiaomiProto.buildUpdateAlarm(alarm), 19, 3, 2, 7).varint)
    }

    @Test
    fun workoutMessages() {
        val status = XiaomiProto.Writer().writeVarint(1, 8).writeVarint(2, 26)
            .writeMessage(10) { writeMessage(20) { writeVarint(3, 1); writeVarint(4, 3) } }.toByteArray()
        assertEquals(IncomingCommand.WorkoutStatus(1, 3), XiaomiProto.parseWearPacket(status))
        val location = XiaomiProto.buildWorkoutLocation(1_800_000_000, 115.2, -8.5, 60.0, 2.5f, 90f)
        fun double(n: Int) = ByteBuffer.wrap(field(location, 10, 40, n).bytes!!).order(ByteOrder.LITTLE_ENDIAN).double
        assertEquals(115.2, double(3), 0.0)
        assertEquals(-8.5, double(4), 0.0)
    }

    @Test
    fun gpxHasOnePointPerFix() {
        val gpx = Workouts.gpx("Outdoor running", listOf(WorkoutGpsPoint(1_800_000_000, -8.5, 115.2, null, null, null)))
        assertTrue(gpx.contains("<trkpt lat=\"-8.5\" lon=\"115.2\"><time>2027-01-15T08:00:00Z</time></trkpt>"))
    }
}
