package app.mymusclemap.data.founder

import app.mymusclemap.domain.entitlement.FounderProgramStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class BackendFounderSnapshotTest {
    @Test
    fun theDeadlineInstantIsKeptAndTheLocalDateFollowsTheZone() {
        val snapshot = BackendFounderSnapshot.parse(
            """
            {
              "status":"ACTIVE_FREE",
              "enrolledAt":"2026-06-01T00:00:00Z",
              "deadlineAt":"2026-07-16T02:00:00Z",
              "progress":{
                "qualifyingWorkouts":1,
                "requiredWorkouts":10,
                "distinctWorkoutDays":1,
                "requiredDistinctWorkoutDays":6
              },
              "temporaryProActive":false,
              "trainingRequirementsComplete":false,
              "feedback":{"submitted":false},
              "testerReport":{"submitted":false}
            }
            """.trimIndent(),
            ZoneId.of("America/Los_Angeles")
        )
        requireNotNull(snapshot)
        assertEquals(Instant.parse("2026-07-16T02:00:00Z"), snapshot.deadlineAt)
        assertEquals(LocalDate.of(2026, 7, 15), snapshot.deadline)
        val state = snapshot.toProgramState()
        assertEquals(snapshot.deadlineAt, state.deadlineAt)
        assertEquals(LocalDate.of(2026, 7, 15), state.deadline)
        assertEquals(FounderProgramStatus.ActiveFree, state.status)
    }
}
