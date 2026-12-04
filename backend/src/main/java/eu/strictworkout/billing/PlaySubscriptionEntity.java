package eu.strictworkout.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "play_subscription")
class PlaySubscriptionEntity {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "purchase_token", nullable = false)
    private String purchaseToken;

    @Column(name = "package_name", nullable = false)
    private String packageName;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "base_plan_id")
    private String basePlanId;

    @Column(name = "subscription_state", nullable = false, length = 64)
    private String subscriptionState;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "expiry_time")
    private Instant expiryTime;

    @Column(name = "auto_renewing", nullable = false)
    private boolean autoRenewing;

    @Column(nullable = false)
    private boolean entitled;

    @Column(name = "linked_user_id")
    private UUID linkedUserId;

    @Column(name = "latest_order_id")
    private String latestOrderId;

    @Column(name = "claim_blocked", nullable = false)
    private boolean claimBlocked;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "retention_hold", nullable = false)
    private boolean retentionHold;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "start_time")
    private Instant startTime;

    @Column(name = "previous_token_hash", length = 64)
    private String previousTokenHash;

    protected PlaySubscriptionEntity() {
    }

    static PlaySubscriptionEntity from(StoredPlaySubscription subscription) {
        PlaySubscriptionEntity entity = new PlaySubscriptionEntity();
        entity.tokenHash = subscription.tokenHash();
        entity.copy(subscription);
        return entity;
    }

    void copy(StoredPlaySubscription subscription) {
        purchaseToken = subscription.purchaseToken();
        packageName = subscription.packageName();
        productId = subscription.productId();
        basePlanId = subscription.basePlanId();
        subscriptionState = subscription.state();
        expiryTime = subscription.expiry();
        autoRenewing = subscription.autoRenewing();
        entitled = subscription.entitled();
        linkedUserId = subscription.linkedUserId();
        latestOrderId = subscription.orderId();
        claimBlocked = subscription.claimBlocked();
        updatedAt = subscription.updatedAt();
        startTime = subscription.grantedAt();
        previousTokenHash = subscription.previousTokenHash();
    }

    Instant getEndedAt() {
        return endedAt;
    }

    void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }

    boolean isRetentionHold() {
        return retentionHold;
    }

    void setRetentionHold(boolean retentionHold) {
        this.retentionHold = retentionHold;
    }

    StoredPlaySubscription toRecord() {
        return new StoredPlaySubscription(
                tokenHash,
                purchaseToken,
                packageName,
                productId,
                basePlanId,
                subscriptionState,
                expiryTime,
                autoRenewing,
                entitled,
                linkedUserId,
                latestOrderId,
                updatedAt,
                claimBlocked,
                startTime,
                previousTokenHash
        );
    }
}
