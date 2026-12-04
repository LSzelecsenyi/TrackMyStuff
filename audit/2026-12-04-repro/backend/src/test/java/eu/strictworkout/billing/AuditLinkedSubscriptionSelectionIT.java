package eu.strictworkout.billing;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AUDIT REPRO. After a subscription replacement both tokens stay linked to the user.
 * findLinked picks the row with the newest updated_at, and the hourly reconcile
 * refreshes the expired predecessor every hour, so current() serves the old token.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditLinkedSubscriptionSelectionIT {

    private static final String PRODUCT = "strict_pro";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Autowired
    private PlaySubscriptionRepository repository;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private PurchaseAccountTags tags;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void currentServesTheExpiredPredecessorAfterAReplacement() throws Exception {
        TokenPlay play = new TokenPlay();
        PlaySubscriptionService service = new PlaySubscriptionService(
                play, repository, "com.strictworkout.app", Set.of(PRODUCT), Clock.systemUTC(), transactions, tags
        );
        UUID user = insertUser("audit-upgrade-user");

        play.byToken.put("old-token", purchase("ACTIVE", Instant.now().plus(Duration.ofDays(20)), true, null));
        assertEquals(PlaySubscriptionService.Status.VERIFIED, service.verify("old-token", PRODUCT, user).status());

        play.byToken.put("old-token", purchase("EXPIRED", Instant.now().minus(Duration.ofHours(1)), false, null));
        play.byToken.put("new-token", purchase("ACTIVE", Instant.now().plus(Duration.ofDays(30)), true, "old-token"));
        PlaySubscriptionService.Outcome upgraded = service.verify("new-token", PRODUCT, user);
        assertEquals(PlaySubscriptionService.Status.VERIFIED, upgraded.status());
        assertTrue(upgraded.subscription().entitled());
        assertEquals("new-token", service.current(user).subscription().purchaseToken());

        Thread.sleep(20);
        assertTrue(service.reconcile(Instant.now().plus(Duration.ofHours(1))) >= 1);

        PlaySubscriptionService.Outcome current = service.current(user);
        assertEquals(PlaySubscriptionService.Status.VERIFIED, current.status());
        assertEquals("old-token", current.subscription().purchaseToken());
        assertFalse(current.subscription().entitled(), "paying user is reported as not entitled");
    }

    private UUID insertUser(String subject) {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("insert into app_user (id, created_at, updated_at) values (?, ?, ?)", userId, now, now);
        jdbc.update(
                """
                insert into external_identity (
                    id, user_id, provider, provider_subject, email, email_verified, created_at, updated_at
                ) values (?, ?, 'GOOGLE', ?, null, true, ?, ?)
                """,
                UUID.randomUUID(), userId, subject, now, now
        );
        return userId;
    }

    private static PlayPurchase purchase(String state, Instant expiry, boolean renew, String linkedToken) {
        return new PlayPurchase(
                "com.strictworkout.app",
                state,
                "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
                "GPA.1",
                List.of(new PlayLineItem(PRODUCT, "monthly", expiry, renew)),
                null,
                linkedToken
        );
    }

    private static final class TokenPlay implements PlayDeveloperApi {
        final Map<String, PlayPurchase> byToken = new ConcurrentHashMap<>();

        @Override
        public PlayPurchase fetch(String packageName, String purchaseToken) {
            return byToken.get(purchaseToken);
        }

        @Override
        public void acknowledge(String packageName, String productId, String purchaseToken) {
        }
    }
}
