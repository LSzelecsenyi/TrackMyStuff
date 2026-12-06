package app.mymusclemap.audit.phase2

import app.mymusclemap.domain.entitlement.FreeAccessDecision
import app.mymusclemap.domain.entitlement.FreeAccessPhase
import app.mymusclemap.domain.entitlement.FreeAccessState
import app.mymusclemap.domain.workout.QuickStartAssembler
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.StartWorkoutGrouping
import app.mymusclemap.domain.workout.TemplateListItem
import app.mymusclemap.domain.workout.TemplateMuscleSummary
import app.mymusclemap.domain.workout.WorkoutTemplate
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * PHASE-2 REPRO (U-11). QuickStartAssembler hides a template whenever a legacy
 * PLANNED row for that template exists today. Entitlement-suspended rows are still
 * PLANNED in the legacy DAO model (sessionStatus null), so the plan disappears
 * from the hub picker even though startScheduled rejects Suspended.
 */
class Phase2SuspendedRowHidesPickerTemplateTest {
    @Test
    fun suspendedLegacyRowRemovesPlanFromPickerWhileCanSchedule() {
        val template = WorkoutTemplate(
            id = 80,
            name = "Pull",
            normalizedName = "pull",
            notes = null,
            archived = false,
            createdAt = 1,
            updatedAt = 1
        )
        val templates = listOf(
            TemplateListItem(
                template = template,
                exerciseCount = 1,
                setCount = 3,
                primaryMuscles = emptyList(),
                muscleSummary = TemplateMuscleSummary(emptyList(), emptyList())
            )
        )
        // Legacy day-sheet row for a suspended occurrence: no session → PLANNED.
        val suspendedToday = ScheduledWorkout(
            id = 30,
            scheduledDate = LocalDate.parse("2026-04-10"),
            templateId = 80,
            templateName = "Pull",
            exerciseCount = 1,
            plannedSetCount = 3,
            templateArchived = false,
            sessionId = null,
            sessionStatus = null,
            createdAt = 1
        )
        val decision = FreeAccessDecision(
            state = FreeAccessState(1, false, FreeAccessPhase.NotRequired),
            selectionRequired = false,
            planLimit = 3,
            customExerciseLimit = 5,
            accessiblePlanIds = setOf(80),
            accessibleCustomExerciseIds = emptySet(),
            loaded = true
        )
        val grouped = StartWorkoutGrouping.group(templates, listOf(suspendedToday), decision)
        assertTrue(grouped.todayPlanned.any { it.templateId == 80L })
        val picker = StartWorkoutGrouping.pickerTemplates(templates, grouped, canSchedule = true)
        assertTrue(
            "suspended ghost row hides the plan from the ordinary start list: $picker",
            picker.none { it.template.id == 80L }
        )
        val assembled = QuickStartAssembler.assemble(templates, listOf(suspendedToday))
        assertTrue(assembled.remainingTemplates.none { it.template.id == 80L })
    }
}
