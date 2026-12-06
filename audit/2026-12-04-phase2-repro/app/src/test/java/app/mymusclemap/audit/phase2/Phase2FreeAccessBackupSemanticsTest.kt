package app.mymusclemap.audit.phase2

import app.mymusclemap.domain.entitlement.FreeAccessLogic
import app.mymusclemap.domain.entitlement.FreeAccessPhase
import app.mymusclemap.domain.entitlement.FreeAccessState
import app.mymusclemap.domain.entitlement.FreeAccessSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PHASE-2 analysis of BUG-21 / Free-access restore semantics.
 *
 * Legitimate former-Pro restore (lastKnownPro=true) opens a Required period when
 * over the Free limit. A crafted NotRequired + lastKnownPro=false state keeps every
 * plan accessible without selection — that is the bypass Phase 1 reported.
 */
class Phase2FreeAccessBackupSemanticsTest {
    private val tenPlans = (1L..10L).map { FreeAccessSubject(it, it) }
    private val noExercises = emptyList<FreeAccessSubject>()

    @Test
    fun legitimateFormerProRestoreRequiresSelectionWhenOverLimit() {
        val restored = FreeAccessState(
            periodId = 3,
            lastKnownPro = true,
            phase = FreeAccessPhase.NotRequired,
            selectedPlanIds = tenPlans.map { it.id }.toSet(),
            catalogCaptured = true
        )
        val next = FreeAccessLogic.reconcile(
            previous = restored,
            grantsPro = false,
            plans = tenPlans,
            customExercises = noExercises
        )
        assertEquals(FreeAccessPhase.Required, next.phase)
        assertFalse(next.lastKnownPro!!)
        val decision = FreeAccessLogic.decide(next, grantsPro = false, tenPlans, noExercises)
        assertTrue(decision.selectionRequired)
        assertTrue(decision.accessiblePlanIds.isEmpty())
    }

    @Test
    fun craftedNotRequiredWithLastKnownProFalseKeepsAllPlansAccessible() {
        val crafted = FreeAccessState(
            periodId = 1,
            lastKnownPro = false,
            phase = FreeAccessPhase.NotRequired,
            selectedPlanIds = tenPlans.map { it.id }.toSet(),
            catalogCaptured = false
        )
        val next = FreeAccessLogic.reconcile(
            previous = crafted,
            grantsPro = false,
            plans = tenPlans,
            customExercises = noExercises
        )
        assertEquals(
            "reconcile keeps crafted NotRequired instead of opening Required",
            FreeAccessPhase.NotRequired,
            next.phase
        )
        val decision = FreeAccessLogic.decide(next, grantsPro = false, tenPlans, noExercises)
        assertFalse(decision.selectionRequired)
        assertEquals(tenPlans.map { it.id }.toSet(), decision.accessiblePlanIds)
    }
}
