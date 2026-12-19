package com.soundhub.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

// The order ID is the correlation ID for the command and its result.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentMessage(int version, String type, UUID messageId, UUID correlationId,
                             Instant occurredAt, UUID orderId, UUID trackId,
                             UUID requestId, UUID paymentId, String failureReason) implements PurchaseMessage {

    public static final String REQUESTED = "PaymentRequested";
    public static final String SUCCEEDED = "PaymentSucceeded";
    public static final String FAILED = "PaymentFailed";

    public PaymentMessage {
        if (version != 1 || type == null || messageId == null || orderId == null || trackId == null
                || occurredAt == null || !orderId.equals(correlationId)) {
            throw new IllegalArgumentException("Invalid payment message envelope");
        }
        boolean valid = switch (type) {
            case REQUESTED -> requestId == null && paymentId == null && failureReason == null;
            case SUCCEEDED -> requestId != null && paymentId != null && failureReason == null;
            case FAILED -> requestId != null && paymentId != null
                    && failureReason != null && !failureReason.isBlank();
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Invalid payment message payload");
        }
    }

    public static PaymentMessage request(UUID orderId, UUID trackId) {
        return new PaymentMessage(1, REQUESTED, UUID.randomUUID(), orderId, Instant.now(),
                orderId, trackId, null, null, null);
    }

    public PaymentMessage result(UUID paymentId, String failureReason) {
        if (!REQUESTED.equals(type)) {
            throw new IllegalStateException("Expected a payment request");
        }
        return new PaymentMessage(1, failureReason == null ? SUCCEEDED : FAILED, UUID.randomUUID(),
                correlationId, Instant.now(), orderId, trackId, messageId, paymentId, failureReason);
    }
}
