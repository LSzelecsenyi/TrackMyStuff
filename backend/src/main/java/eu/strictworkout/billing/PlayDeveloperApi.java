package eu.strictworkout.billing;

import java.time.Instant;
import java.util.List;

record PlayLineItem(
        String productId,
        String basePlanId,
        Instant expiry,
        boolean autoRenewing
) {
}

record PlayPurchase(
        String packageName,
        String state,
        String acknowledgementState,
        String orderId,
        List<PlayLineItem> lineItems,
        String obfuscatedAccountId,
        String linkedPurchaseToken,
        Instant startTime
) {
    PlayPurchase(
            String packageName,
            String state,
            String acknowledgementState,
            String orderId,
            List<PlayLineItem> lineItems,
            String obfuscatedAccountId,
            String linkedPurchaseToken
    ) {
        this(packageName, state, acknowledgementState, orderId, lineItems, obfuscatedAccountId, linkedPurchaseToken, null);
    }

    PlayPurchase(
            String packageName,
            String state,
            String acknowledgementState,
            String orderId,
            List<PlayLineItem> lineItems
    ) {
        this(packageName, state, acknowledgementState, orderId, lineItems, null, null, null);
    }
}

enum PlayApiFailure {
    NOT_CONFIGURED,
    INVALID_TOKEN,
    UNAVAILABLE
}

final class PlayApiException extends RuntimeException {
    final PlayApiFailure failure;

    PlayApiException(PlayApiFailure failure) {
        super(failure.name());
        this.failure = failure;
    }
}

interface PlayDeveloperApi {
    PlayPurchase fetch(String packageName, String purchaseToken);

    void acknowledge(String packageName, String productId, String purchaseToken);
}
