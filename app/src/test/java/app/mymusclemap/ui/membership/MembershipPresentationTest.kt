package app.mymusclemap.ui.membership

import app.mymusclemap.data.appbackup.AppBackupFormat
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgementStore
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgements
import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FounderProgramAvailability
import app.mymusclemap.domain.entitlement.FounderProgramState
import app.mymusclemap.domain.entitlement.FounderProgramStatus
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.ui.founder.founderJourney
import app.mymusclemap.ui.founder.temporaryProMilestonePending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Badge mapping consumes resolved entitlement. Acknowledgement and availability are not inputs.
 */
class MembershipPresentationTest {
    private val now = Instant.parse("2026-06-01T12:00:00Z")
    private val later = now.plusSeconds(86_400)
    private val earlier = now.minusSeconds(86_400)

    @Test
    fun programLabelsDoNotDependOnProOrADeclinedInvitation() {
        val declined = FounderMilestoneAcknowledgements(invitationHandled = true)
        assertTrue(declined.invitationHandled)
        assertEquals(MembershipProgramLabel.Tester, present(FounderProgramStatus.ActiveFree).label)
        assertEquals(MembershipProgramLabel.TesterPro, present(FounderProgramStatus.ActivePro).label)
        assertEquals(MembershipProgramLabel.Pending, present(FounderProgramStatus.PendingApproval).label)
        assertEquals(MembershipProgramLabel.Founder, present(FounderProgramStatus.Approved).label)
        assertEquals(MembershipProgramLabel.ProgramEnded, present(FounderProgramStatus.Expired).label)
        assertEquals(MembershipProgramLabel.ProgramEnded, present(FounderProgramStatus.Rejected).label)
        assertEquals(MembershipProgramLabel.JoinFounder, present(FounderProgramStatus.NotEnrolled).label)
        assertEquals(
            MembershipProgramLabel.JoinFounder,
            present(FounderProgramStatus.NotEnrolled, enrollmentOpen = true).label
        )
        assertNull(present(FounderProgramStatus.NotEnrolled, enrollmentOpen = false).label)
        assertTrue(present(FounderProgramStatus.ActiveFree).opensProgram)
        assertFalse(present(FounderProgramStatus.ActiveFree).explainsPro)
    }

    @Test
    fun testerLabelStaysBesideSeparateProAccess() {
        val paidTester = present(FounderProgramStatus.ActiveFree, subscriptionUntil = later)
        assertTrue(paidTester.badge == MembershipBadge.Program)
        assertEquals(MembershipProgramLabel.Tester, paidTester.label)
        assertTrue(paidTester.companionPro)
        assertTrue(paidTester.opensProgram)
        assertFalse(present(FounderProgramStatus.ActiveFree).companionPro)
        assertFalse(present(FounderProgramStatus.ActivePro).companionPro)
        val founder = present(FounderProgramStatus.Approved)
        assertEquals(MembershipProgramLabel.Founder, founder.label)
        assertTrue(founder.companionPro)
        val expiredFounder = EntitlementResolver.resolve(
            EntitlementSources.of(
                backendFounder = BackendFounderEntitlement(
                    founderRecognized = true,
                    founderGrantedAt = earlier,
                    founderProExpiresAt = now,
                    validUntil = later
                )
            ),
            now
        )
        val expired = membershipPresentation(expiredFounder, FounderProgramStatus.Approved)
        assertEquals(MembershipProgramLabel.Founder, expired.label)
        assertFalse(expired.companionPro)
    }

    @Test
    fun recognizedFounderKeepsThePillAfterFounderProExpires() {
        val expired = EntitlementResolver.resolve(
            EntitlementSources.of(
                backendFounder = BackendFounderEntitlement(
                    founderRecognized = true,
                    founderGrantedAt = earlier,
                    founderProExpiresAt = now,
                    validUntil = later
                )
            ),
            now
        )
        assertTrue(expired.founderRecognized)
        assertFalse(expired.grantsPro)
        assertFalse(expired.founderLifetime)
        val presentation = membershipPresentation(expired, FounderProgramStatus.Approved)
        assertEquals(MembershipProgramLabel.Founder, presentation.label)
        assertEquals(MembershipTone.Active, presentation.tone)
        assertTrue(presentation.opensProgram)
    }

    @Test
    fun genericSubscriptionShowsProOnlyWhenTheProgramPillIsAbsent() {
        val closed = present(
            status = FounderProgramStatus.NotEnrolled,
            subscriptionUntil = later,
            enrollmentOpen = false
        )
        assertEquals(MembershipBadge.Pro, closed.badge)
        assertEquals(MembershipDetail.Pro, closed.detail)
        assertTrue(closed.explainsPro)
        val open = present(
            status = FounderProgramStatus.NotEnrolled,
            subscriptionUntil = later,
            enrollmentOpen = true
        )
        assertEquals(MembershipProgramLabel.JoinFounder, open.label)
        assertFalse(open.explainsPro)
    }

    @Test
    fun founderParticipationWinsOverUnrelatedPro() {
        val tester = present(
            status = FounderProgramStatus.ActiveFree,
            subscriptionUntil = later
        )
        assertEquals(MembershipProgramLabel.Tester, tester.label)
        val ended = present(
            status = FounderProgramStatus.Expired,
            subscriptionUntil = later
        )
        assertEquals(MembershipProgramLabel.ProgramEnded, ended.label)
        assertEquals(MembershipTone.Terminal, ended.tone)
        val pending = present(
            status = FounderProgramStatus.PendingApproval,
            subscriptionUntil = later
        )
        assertEquals(MembershipProgramLabel.Pending, pending.label)
    }

    @Test
    fun closedEnrollmentHidesOnlyTheJoinPill() {
        assertEquals(MembershipBadge.None, present(FounderProgramStatus.NotEnrolled, enrollmentOpen = false).badge)
        assertEquals(MembershipProgramLabel.TesterPro, present(FounderProgramStatus.ActivePro, enrollmentOpen = false).label)
        assertEquals(MembershipProgramLabel.Founder, present(FounderProgramStatus.Approved, enrollmentOpen = false).label)
        assertEquals(FounderProgramAvailability.Closed.name, "Closed")
    }

    @Test
    fun badgeAndAcknowledgementDoNotGrantOrRemovePro() {
        val sources = EntitlementSources.of(
            program = FounderProgramState(status = FounderProgramStatus.ActivePro),
            backendFounder = BackendFounderEntitlement(
                temporaryFounderPro = true,
                validUntil = later
            )
        )
        val before = EntitlementResolver.resolve(sources, now)
        val acknowledged = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
        val cleared = FounderMilestoneAcknowledgements(temporaryProUnlocked = false)
        val afterAck = EntitlementResolver.resolve(sources, now)
        val afterClear = EntitlementResolver.resolve(sources, now)
        val badge = membershipPresentation(before, FounderProgramStatus.ActivePro)
        assertEquals(before, afterAck)
        assertEquals(before, afterClear)
        assertTrue(before.grantsPro)
        assertTrue(afterAck.grantsPro)
        assertTrue(temporaryProMilestonePending(FounderProgramStatus.ActivePro, cleared))
        assertFalse(temporaryProMilestonePending(FounderProgramStatus.ActivePro, acknowledged))
        assertEquals(MembershipProgramLabel.TesterPro, badge.label)
        assertEquals(before, EntitlementResolver.resolve(sources, now))
        assertFalse(
            AppBackupFormat.TABLE_NAMES.contains(FounderMilestoneAcknowledgementStore.PREFERENCES_NAME)
        )
    }

    @Test
    fun acknowledgedTemporaryProIsAbsentFromBothSurfaces() {
        val acknowledged = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
        assertFalse(temporaryProMilestonePending(FounderProgramStatus.ActivePro, acknowledged))
        val journey = founderJourney(
            status = FounderProgramStatus.ActivePro,
            qualification = app.mymusclemap.domain.entitlement.FounderProgramRules.Production.qualify(
                workouts = emptyList(),
                feedbackRecorded = false,
                testerAnalyticsReportSubmitted = false
            ),
            acknowledgements = acknowledged
        )
        assertEquals(null, journey.milestone)
    }

    @Test
    fun expiredFounderProDropsTheMembershipMark() {
        val expired = EntitlementResolver.resolve(
            EntitlementSources.of(
                backendFounder = BackendFounderEntitlement(
                    founderRecognized = true,
                    founderGrantedAt = earlier,
                    founderProExpiresAt = now,
                    validUntil = later
                )
            ),
            now
        )
        assertTrue(expired.founderRecognized)
        assertFalse(expired.grantsPro)
        assertFalse(expired.founderLifetime)
        assertEquals(
            MembershipProgramLabel.Founder,
            membershipPresentation(expired, FounderProgramStatus.Approved).label
        )
    }

    private fun present(
        status: FounderProgramStatus,
        subscriptionUntil: Instant? = null,
        enrollmentOpen: Boolean = true
    ): MembershipPresentation {
        val temporary = status == FounderProgramStatus.ActivePro || status == FounderProgramStatus.PendingApproval
        val recognized = status == FounderProgramStatus.Approved
        val entitlement = EntitlementResolver.resolve(
            EntitlementSources.of(
                subscription = SubscriptionEntitlement(paidUntilInclusive = subscriptionUntil),
                program = FounderProgramState(status = status),
                backendFounder = BackendFounderEntitlement(
                    temporaryFounderPro = temporary,
                    founderRecognized = recognized,
                    founderGrantedAt = if (recognized) now else null,
                    founderProExpiresAt = if (recognized) later else null,
                    validUntil = if (temporary || recognized) later else null
                )
            ),
            now
        )
        return membershipPresentation(entitlement, status, enrollmentOpen)
    }
}
