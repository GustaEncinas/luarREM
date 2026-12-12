package dev.smartalarm.watch.sleepsession

import dev.smartalarm.watch.motionsensing.Epoch
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SleepSessionTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private val six = LocalTime.of(6, 0)

    // ---- nextCeiling ----

    @Test fun ceiling_beforeTheTime_isToday() {
        val now = ZonedDateTime.of(2026, 12, 12, 5, 0, 0, 0, sp)
        assertEquals(ZonedDateTime.of(2026, 12, 12, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_afterTheTime_isTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 12, 23, 10, 0, 0, sp)
        assertEquals(ZonedDateTime.of(2026, 12, 13, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_rollsOverMonthAndYear() {
        val now = ZonedDateTime.of(2026, 12, 31, 22, 0, 0, 0, sp)
        assertEquals(ZonedDateTime.of(2027, 1, 1, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_equalToNow_isTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 12, 6, 0, 0, 0, sp)
        assertEquals(ZonedDateTime.of(2026, 12, 13, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_sameMinuteButSecondsLater_isTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 12, 6, 0, 30, 0, sp)
        assertEquals(ZonedDateTime.of(2026, 12, 13, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_oneMinuteAhead_isToday() {
        val now = ZonedDateTime.of(2026, 12, 12, 5, 59, 59, 0, sp)
        assertEquals(ZonedDateTime.of(2026, 12, 12, 6, 0, 0, 0, sp), nextCeiling(now, six))
    }

    @Test fun ceiling_inDstGap_shiftsForwardByTheGap() {
        // New York springs forward 2026-03-08 02:00 -> 03:00; 02:30 does not exist that day.
        val ny = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 3, 7, 23, 0, 0, 0, ny)
        assertEquals(ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, ny), nextCeiling(now, LocalTime.of(2, 30)))
    }

    @Test fun ceiling_afterDstGapDay_keepsWallClockTimeNextDay() {
        // Already past 03:30 on the gap day: tomorrow's ceiling is a plain 02:30, not 03:30.
        val ny = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 3, 8, 4, 0, 0, 0, ny)
        assertEquals(ZonedDateTime.of(2026, 3, 9, 2, 30, 0, 0, ny), nextCeiling(now, LocalTime.of(2, 30)))
    }

    // ---- bootAction ----

    private val min = 60_000L
    private val ceiling = 1_000_000_000L

    @Test fun boot_ceilingInFuture_resumes() {
        assertEquals(BootAction.RESUME, bootAction(ceiling, ceiling - 1))
    }

    @Test fun boot_ceilingJustPassed_rings() {
        assertEquals(BootAction.RING, bootAction(ceiling, ceiling))
    }

    @Test fun boot_ceilingPassedUnder10Min_rings() {
        assertEquals(BootAction.RING, bootAction(ceiling, ceiling + 10 * min - 1))
    }

    @Test fun boot_ceilingPassed10MinOrMore_clears() {
        assertEquals(BootAction.CLEAR, bootAction(ceiling, ceiling + 10 * min))
    }

    @Test fun boot_noSession_clears() {
        assertEquals(BootAction.CLEAR, bootAction(NO_SESSION, ceiling))
    }

    // ---- parseEpochs ----

    @Test fun csv_skipsHeaderAndMalformedLines() {
        val lines = listOf(
            "start_iso,start_millis,activity",
            "1970-01-01T00:01:00Z,60000,12",
            "",
            "garbage",
            "1970-01-01T00:02:00Z,oops,5",
            "1970-01-01T00:03:00Z,180000,0",
            "1970-01-01T00:04:00Z,240000", // write cut short by a crash
        )
        assertEquals(listOf(Epoch(60_000, 12), Epoch(180_000, 0)), parseEpochs(lines))
    }
}
