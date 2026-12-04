package eu.strictworkout.billing;

import eu.strictworkout.auth.StrictUserAuthentication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
class BillingController {

    private final PlaySubscriptionService subscriptions;
    private final GooglePushAuthenticator push;
    private final Clock clock;
    private final PurchaseAccountTags tags;

    BillingController(PlaySubscriptionService subscriptions, GooglePushAuthenticator push, Clock clock) {
        this(subscriptions, push, clock, PurchaseAccountTags.disabled());
    }

    @Autowired
    BillingController(
            PlaySubscriptionService subscriptions,
            GooglePushAuthenticator push,
            Clock clock,
            PurchaseAccountTags tags
    ) {
        this.subscriptions = subscriptions;
        this.push = push;
        this.clock = clock;
        this.tags = tags == null ? PurchaseAccountTags.disabled() : tags;
    }

    @PostMapping("/api/v1/billing/subscriptions/verify")
    ResponseEntity<?> verify(@RequestBody VerifyRequest request) {
        UUID user = currentUser();
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHENTICATED"));
        }
        PlaySubscriptionService.Outcome outcome = subscriptions.verify(
                request.purchaseToken(),
                request.productId(),
                user
        );
        return switch (outcome.status()) {
            case VERIFIED -> ResponseEntity.ok(body(outcome.subscription(), user));
            case NOT_CONFIGURED, UNAVAILABLE -> ResponseEntity.status(503).body(Map.of("status", outcome.status().name()));
            case CONFLICT -> ResponseEntity.status(409).body(Map.of("status", "CONFLICT"));
            default -> ResponseEntity.badRequest().body(Map.of("status", outcome.status().name()));
        };
    }

    @GetMapping("/api/v1/billing/purchase-account")
    ResponseEntity<?> purchaseAccount() {
        UUID user = currentUser();
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHENTICATED"));
        }
        if (!tags.enabled()) {
            return ResponseEntity.status(503).body(Map.of("status", "NOT_CONFIGURED"));
        }
        return tags.tagFor(user)
                .<ResponseEntity<?>>map(tag -> ResponseEntity.ok(Map.of("obfuscatedAccountId", tag)))
                .orElseGet(() -> ResponseEntity.status(503).body(Map.of("status", "NOT_CONFIGURED")));
    }

    @GetMapping("/api/v1/billing/subscriptions/current")
    ResponseEntity<?> current() {
        UUID user = currentUser();
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHENTICATED"));
        }
        PlaySubscriptionService.Outcome outcome = subscriptions.current(user);
        return switch (outcome.status()) {
            case VERIFIED -> ResponseEntity.ok(body(outcome.subscription(), user));
            case ABSENT -> ResponseEntity.ok(Map.of("status", "ABSENT"));
            case NOT_CONFIGURED, UNAVAILABLE ->
                    ResponseEntity.status(503).body(Map.of("status", outcome.status().name()));
            case CONFLICT -> ResponseEntity.status(409).body(Map.of("status", "CONFLICT"));
            case INVALID_TOKEN, PRODUCT_MISMATCH, PACKAGE_MISMATCH, DUPLICATE ->
                    ResponseEntity.badRequest().body(Map.of("status", outcome.status().name()));
        };
    }

    @PostMapping("/api/v1/billing/rtdn")
    ResponseEntity<?> rtdn(
            @org.springframework.web.bind.annotation.RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody String body
    ) {
        if (!push.configured()) {
            return ResponseEntity.status(503).body(Map.of("status", "NOT_CONFIGURED"));
        }
        if (!push.verify(authorization)) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHORIZED"));
        }
        ParsedRtdn parsed = ParsedRtdn.parse(body);
        if (!parsed.subscription()) {
            return ResponseEntity.noContent().build();
        }
        subscriptions.onNotification(
                parsed.messageId(),
                parsed.eventTime(),
                parsed.packageName(),
                parsed.purchaseToken(),
                parsed.notificationType()
        );
        return ResponseEntity.noContent().build();
    }

    @Scheduled(fixedDelay = 3_600_000L)
    void reconcileMissedNotifications() {
        subscriptions.reconcile(clock.instant());
    }

    private Map<String, Object> body(StoredPlaySubscription subscription, UUID user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("productId", subscription.productId());
        body.put("basePlanId", subscription.basePlanId());
        body.put("state", subscription.state());
        body.put("expiresAt", subscription.expiry() == null ? null : subscription.expiry().toString());
        body.put("autoRenewing", subscription.autoRenewing());
        body.put("entitled", subscription.entitled());
        PlaySubscriptionService.SubscriptionCoverage coverage = user == null
                ? PlaySubscriptionService.SubscriptionCoverage.unknown()
                : subscriptions.coverage(user);
        if (subscription.entitled() && coverage.intervals().isEmpty()) {
            coverage = PlaySubscriptionService.SubscriptionCoverage.unknown();
        }
        body.put("coverageKnown", coverage.known());
        List<Map<String, String>> intervals = new ArrayList<>();
        for (PlaySubscriptionService.CoverageInterval interval : coverage.intervals()) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("start", interval.start().toString());
            row.put("end", interval.end().toString());
            intervals.add(row);
        }
        body.put("coverage", intervals);
        return body;
    }

    private static UUID currentUser() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof StrictUserAuthentication authentication) {
            return authentication.getStrictPrincipal().userId();
        }
        return null;
    }

    public record VerifyRequest(String purchaseToken, String productId) {
    }
}
