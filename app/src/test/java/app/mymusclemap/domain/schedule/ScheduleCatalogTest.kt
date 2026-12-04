package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleCatalogTest {
    @Test
    fun blankAndOversizedNamesAreRejected() {
        assertEquals(ScheduleNameError.Blank, ScheduleNaming.validate(ScheduleNaming.displayName("   ")))
        assertEquals(
            ScheduleNameError.TooLong,
            ScheduleNaming.validate(ScheduleNaming.displayName("a".repeat(81)))
        )
        assertNull(ScheduleNaming.validate(ScheduleNaming.displayName("  Push   A  ")))
        assertEquals("Push A", ScheduleNaming.displayName("  Push   A  "))
    }

    @Test
    fun weeklyCycleIsShownOnlyWhenTheLengthMatches() {
        assertEquals(ScheduleCycleMode.WEEKLY, scheduleCycle("WEEKLY", 7)!!.mode)
        assertNull(scheduleCycle("WEEKLY", 6))
        assertNull(scheduleCycle("NOPE", 7))
    }
}
