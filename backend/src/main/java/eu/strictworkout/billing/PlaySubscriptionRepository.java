package eu.strictworkout.billing;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

record StoredPlaySubscription(
        String tokenHash,
        String purchaseToken,
        String packageName,
        String productId,
        String basePlanId,
        String state,
        Instant expiry,
        boolean autoRenewing,
        boolean entitled,
        UUID linkedUserId,
        String orderId,
        Instant updatedAt,
        boolean claimBlocked,
        Instant grantedAt,
        String previousTokenHash
) {
}

interface PlaySubscriptionRepository {
    Optional<StoredPlaySubscription> find(String tokenHash);

    /**
     * The newest subscription linked to this account. Empty when the user has none.
     * The caller decides whether to re-read Play; this lookup does not write.
     */
    Optional<StoredPlaySubscription> findLinked(UUID userId);

    List<StoredPlaySubscription> findAllLinked(UUID userId);

    StoredPlaySubscription save(StoredPlaySubscription subscription);

    /**
     * Holds a database lock for these token hashes until the surrounding transaction ends.
     * Hashes are locked in sorted order. The in-memory test double releases its lock in {@link #unlockTokens()}.
     */
    void lockTokens(Collection<String> tokenHashes);

    void unlockTokens();

    List<StoredPlaySubscription> reconciliationCandidates(Instant now);

    /**
     * @return false when this Pub/Sub message was already recorded
     */
    boolean rememberMessage(String messageId, Instant eventTime, int notificationType);
}
