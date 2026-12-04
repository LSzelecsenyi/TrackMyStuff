package app.mymusclemap.domain.entitlement

import app.mymusclemap.domain.schedule.ScheduleCatalogAccess
import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingAccessPolicyTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z")

    @Test
    fun schedulingFollowsTheEffectiveGrantAndKeepsDeletion() {
        assertFalse(canSchedule(EntitlementSources()))
        assertTrue(canDelete(EntitlementSources()))

        val paidUntil = now.plusSeconds(3_600)
        assertTrue(canSchedule(EntitlementSources.of(
            subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil)
        )))
        assertFalse(canSchedule(
            EntitlementSources.of(subscription = SubscriptionEntitlement(paidUntilInclusive = now.minusSeconds(1)))
        ))

        val lifetime = EntitlementSources.of(
            subscription = SubscriptionEntitlement(paidUntilInclusive = now.minusSeconds(1)),
            founderLifetime = FounderLifetimeEntitlement(active = true)
        )
        assertTrue(canSchedule(lifetime))

        val temporary = EntitlementSources.of(
            backendFounder = BackendFounderEntitlement(
                temporaryFounderPro = true,
                validUntil = now.plusSeconds(3_600)
            )
        )
        assertTrue(canSchedule(temporary))

        val promotion = EntitlementSources.of(
            promotionalPro = PromotionalProEntitlement(expiresAt = now.plusSeconds(60))
        )
        assertTrue(canSchedule(promotion))

        val overlapping = EntitlementSources.of(
            subscription = SubscriptionEntitlement(paidUntilInclusive = now.plusSeconds(30)),
            promotionalPro = PromotionalProEntitlement(expiresAt = now.plusSeconds(3_600))
        )
        assertTrue(canSchedule(overlapping, now.plusSeconds(31)))
        assertFalse(canSchedule(overlapping, now.plusSeconds(3_600)))

        val renewed = EntitlementSources.of(
            subscription = SubscriptionEntitlement(paidUntilInclusive = now.plusSeconds(3_600))
        )
        assertTrue(canSchedule(renewed))
        assertTrue(FeatureAccessPolicy(resolve(renewed)).scheduling().canEdit)
        assertTrue(FeatureAccessPolicy(resolve(EntitlementSources())).scheduling().canDelete)
    }

    private fun canSchedule(sources: EntitlementSources, at: Instant = now): Boolean {
        return FeatureAccessPolicy(resolve(sources, at)).scheduling().canCreate &&
            ScheduleCatalogAccess.canManage(PolicyBackedEntitlements(FeatureAccessPolicy(resolve(sources, at))))
    }

    private fun canDelete(sources: EntitlementSources): Boolean {
        return FeatureAccessPolicy(resolve(sources)).scheduling().canDelete
    }

    private fun resolve(sources: EntitlementSources, at: Instant = now): EffectiveEntitlement {
        return EntitlementResolver.resolve(sources, at)
    }
}
