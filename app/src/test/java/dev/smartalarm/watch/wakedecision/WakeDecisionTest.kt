package dev.smartalarm.watch.wakedecision

import dev.smartalarm.watch.motionsensing.Epoch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeDecisionTest {
    private val min = 60_000L

    /** One epoch per minute starting at [start], with the given activities. */
    private fun run(start: Long, vararg activity: Int) =
        activity.mapIndexed { i, a -> Epoch(start + i * min, a) }

    private fun still(start: Long, n: Int, a: Int = 0) = List(n) { Epoch(start + it * min, a) }

    // ---- sleepOnset ----

    @Test fun onset_15StillEpochs_returnsFirstStart() {
        assertEquals(1_000_000L, WakeDecision.sleepOnset(still(1_000_000L, 15)))
    }

    @Test fun onset_14StillEpochs_isNull() {
        assertNull(WakeDecision.sleepOnset(still(0, 14)))
    }

    @Test fun onset_emptyList_isNull() {
        assertNull(WakeDecision.sleepOnset(emptyList()))
    }

    @Test fun onset_oneMinuteGapBreaksRun() {
        val e = still(0, 8) + still(9 * min, 7) // minute 8 missing
        assertNull(WakeDecision.sleepOnset(e))
    }

    @Test fun onset_movementResetsCount() {
        val e = still(0, 10) + Epoch(10 * min, 200) + still(11 * min, 15)
        assertEquals(11 * min, WakeDecision.sleepOnset(e))
    }

    @Test fun onset_movementSplitsRunsBelowThreshold() {
        val e = still(0, 14) + Epoch(14 * min, 200) + still(15 * min, 14)
        assertNull(WakeDecision.sleepOnset(e))
    }

    @Test fun onset_activityEqualStillMaxCountsAsStill() {
        assertEquals(0L, WakeDecision.sleepOnset(still(0, 15, a = 10)))
    }

    @Test fun onset_activityAboveStillMaxIsNotStill() {
        assertNull(WakeDecision.sleepOnset(still(0, 15, a = 11)))
    }

    @Test fun onset_respectsCustomConfig() {
        assertEquals(0L, WakeDecision.sleepOnset(still(0, 3), WakeConfig(onsetStillEpochs = 3)))
    }

    // ---- shouldWakeNow ----

    private val ceiling = 10_000 * min
    private val windowStart = ceiling - 30 * min

    /** Night: still run ending well before the window, then a final epoch with [lastActivity] at [lastStart]. */
    private fun night(lastStart: Long, lastActivity: Int) =
        still(windowStart - 100 * min, 20) + Epoch(lastStart, lastActivity)

    @Test fun wake_inWindowWithMovementAndOnset_true() {
        val e = night(windowStart + 5 * min, 100)
        assertTrue(WakeDecision.shouldWakeNow(e, windowStart + 6 * min, ceiling))
    }

    @Test fun wake_nowExactlyAtWindowStart_eligible() {
        val e = night(windowStart, 100)
        assertTrue(WakeDecision.shouldWakeNow(e, windowStart, ceiling))
    }

    @Test fun wake_nowOneMsBeforeWindow_false() {
        val e = night(windowStart, 100)
        assertFalse(WakeDecision.shouldWakeNow(e, windowStart - 1, ceiling))
    }

    @Test fun wake_nowExactlyAtCeiling_false() {
        val e = night(ceiling - min, 100)
        assertFalse(WakeDecision.shouldWakeNow(e, ceiling, ceiling))
    }

    @Test fun wake_nowOneMsBeforeCeiling_true() {
        val e = night(ceiling - min, 100)
        assertTrue(WakeDecision.shouldWakeNow(e, ceiling - 1, ceiling))
    }

    @Test fun wake_nowAfterCeiling_false() {
        val e = night(ceiling - min, 100)
        assertFalse(WakeDecision.shouldWakeNow(e, ceiling + 5 * min, ceiling))
    }

    @Test fun wake_noOnset_false() {
        val e = still(windowStart - 5 * min, 5) + Epoch(windowStart, 100)
        assertFalse(WakeDecision.shouldWakeNow(e, windowStart + min, ceiling))
    }

    @Test fun wake_lastEpochBeforeWindow_false() {
        val e = night(windowStart - min, 100)
        assertFalse(WakeDecision.shouldWakeNow(e, windowStart + 2 * min, ceiling))
    }

    @Test fun wake_lastEpochStill_false() {
        val e = night(windowStart + 5 * min, 49)
        assertFalse(WakeDecision.shouldWakeNow(e, windowStart + 6 * min, ceiling))
    }

    @Test fun wake_lastActivityExactlyMoveMin_true() {
        val e = night(windowStart + 5 * min, 50)
        assertTrue(WakeDecision.shouldWakeNow(e, windowStart + 6 * min, ceiling))
    }

    @Test fun wake_emptyList_false() {
        assertFalse(WakeDecision.shouldWakeNow(emptyList(), windowStart + min, ceiling))
    }
}
