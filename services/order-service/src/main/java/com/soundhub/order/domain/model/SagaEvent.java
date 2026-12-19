package com.soundhub.order.domain.model;

import java.util.UUID;

public record SagaEvent(Type type, UUID eventId, UUID orderId, UUID trackId, UUID requestId,
                        UUID paymentId, UUID licenseId, String failureReason, String ownerUid) {
    public SagaEvent(Type type, UUID eventId, UUID orderId, UUID trackId, UUID requestId,
                     UUID paymentId, UUID licenseId, String failureReason) {
        this(type, eventId, orderId, trackId, requestId, paymentId, licenseId, failureReason, null);
    }

    public enum Type {
        ORDER_RESERVED, PAYMENT_SUCCEEDED, PAYMENT_FAILED, LICENSE_ISSUED, LICENSE_FAILED,
        CANCELLATION_REQUESTED, RESERVATION_EXPIRED, LICENSE_REVOKED, PAYMENT_REFUNDED, RESERVATION_RELEASED
    }

    public static SagaEvent reserved(Order order, String ownerUid) {
        return new SagaEvent(Type.ORDER_RESERVED, UUID.randomUUID(), order.id(), order.trackId(),
                null, null, null, null, ownerUid);
    }

    public boolean matches(SagaEvent incoming) {
        // Earlier orders stored the failed payment identifiers without a reason.
        if (type == Type.PAYMENT_FAILED && failureReason == null) {
            return new SagaEvent(type, eventId, orderId, trackId, requestId, paymentId,
                    licenseId, incoming.failureReason()).equals(incoming);
        }
        return equals(incoming);
    }
}
