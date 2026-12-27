package com.pimentel.band9uploader.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepRecordIdentityTest {
    @Test
    fun aGrowingNightKeepsItsIdAndAnUnchangedOneIsSkipped() {
        val first = SleepRecordIdentity.plan(emptyList(), listOf(DetectedSleep(1_000, 5_000, "a")), force = false)
        val grown = SleepRecordIdentity.plan(first.rows, listOf(DetectedSleep(900, 9_000, "b")), force = false)
        assertEquals(first.planned.single().clientRecordId, grown.planned.single().clientRecordId)
        assertEquals(9_000, grown.planned.single().endSec)
        val same = SleepRecordIdentity.plan(grown.rows, listOf(DetectedSleep(900, 9_000, "b")), force = false)
        assertTrue(same.planned.isEmpty())
    }
}
