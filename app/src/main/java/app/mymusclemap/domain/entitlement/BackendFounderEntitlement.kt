package app.mymusclemap.domain.entitlement

import java.time.Instant

data class SpecialAchievementGrant(
    val key: String,
    val grantedAt: Instant
)

/**
 * Last account entitlement read from the backend.
 * A missing or elapsed [validUntil] is not a grant. Local Founder status is not this value.
 * [userId] binds the cache to one signed-in account. Special grants never grant Pro.
 */
data class BackendFounderEntitlement(
    val temporaryFounderPro: Boolean = false,
    val founderLifetime: Boolean = false,
    val validUntil: Instant? = null,
    val userId: String? = null,
    val founderGrantedAt: Instant? = null,
    val specialGrants: List<SpecialAchievementGrant> = emptyList(),
    /** Approved Founding Member. Stays true after Founder Pro expires. */
    val founderRecognized: Boolean = false,
    /** End of the 12-month Founder Pro grant. Null when that grant is absent. */
    val founderProExpiresAt: Instant? = null
) {
    fun trusted(now: Instant): BackendFounderEntitlement {
        val until = validUntil ?: return BackendFounderEntitlement()
        if (now.isAfter(until)) {
            return BackendFounderEntitlement()
        }
        return this
    }

    /**
     * The trust window elapsed on a snapshot that recorded Founder Pro.
     * That is not an authoritative revocation and not a verified expiration.
     * [trusted] still grants nothing, so feature gates stay closed.
     */
    fun unknownFounderProAuthority(now: Instant): Boolean {
        val until = validUntil ?: return false
        if (!now.isAfter(until)) {
            return false
        }
        return founderLifetime || temporaryFounderPro || founderProExpiresAt != null
    }

    /** A stored read that did not record Founder Pro. Trust may already have elapsed. */
    fun recordsVerifiedFounderAbsence(): Boolean {
        if (validUntil == null) {
            return false
        }
        return !founderLifetime && !temporaryFounderPro && founderProExpiresAt == null
    }

    /** Founder Pro ends at [founderProExpiresAt] even when the cache itself is still trusted. */
    fun founderProActive(now: Instant): Boolean {
        val expiresAt = founderProExpiresAt ?: return false
        return now.isBefore(expiresAt)
    }

    fun specialGrantedAtMillis(key: String): Long? {
        return specialGrants.firstOrNull { it.key == key }?.grantedAt?.toEpochMilli()
    }
}

/**
 * Result of the latest account-entitlement read.
 * [Failed] is a transport error, HTTP 5xx, or HTTP 401. None of those is a verified
 * statement that Founder Pro is absent. [Verified] is a successful entitlement payload,
 * including one that says the account is not Founder.
 */
enum class FounderAuthorityLookup {
    Unread,
    NoAccount,
    Failed,
    Verified
}

/** What the entitlement request returned, without the payload. */
enum class FounderLookupEvent {
    Loaded,
    NoSession,
    Unavailable,
    Unauthenticated
}

fun nextFounderLookup(previous: FounderAuthorityLookup, event: FounderLookupEvent): FounderAuthorityLookup {
    return when (event) {
        FounderLookupEvent.Loaded -> FounderAuthorityLookup.Verified
        FounderLookupEvent.NoSession ->
            if (previous == FounderAuthorityLookup.Failed) {
                FounderAuthorityLookup.Failed
            } else {
                FounderAuthorityLookup.NoAccount
            }
        FounderLookupEvent.Unavailable,
        FounderLookupEvent.Unauthenticated -> FounderAuthorityLookup.Failed
    }
}

/**
 * True when a failed lookup left no trusted snapshot and no stored "not Founder" read.
 * An empty cache after device migration, backup restore, or an authentication failure
 * is this state. A stored negative read is not, so a confirmed Free account can still downgrade.
 */
fun founderAbsenceUnverified(
    lookup: FounderAuthorityLookup,
    cache: BackendFounderEntitlement,
    now: Instant
): Boolean {
    if (lookup != FounderAuthorityLookup.Failed) {
        return false
    }
    val until = cache.validUntil
    if (until != null && !now.isAfter(until)) {
        return false
    }
    return !cache.recordsVerifiedFounderAbsence()
}
