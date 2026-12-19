package com.soundhub.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CompensationMessage(int version, String type, UUID messageId, UUID correlationId,
        Instant occurredAt, UUID orderId, UUID trackId, UUID paymentId, UUID licenseId,
        UUID requestId) implements PurchaseMessage {

    public enum Action {
        REVOKE_LICENSE("LicenseRevoked", "license.command.revocations.v1"),
        REFUND_PAYMENT("PaymentRefunded", "payment.command.refunds.v1"),
        RELEASE_ORDER_RESERVATION("ReservationReleased", "reservation.releases.v1");

        public final String result;
        public final String queue;

        Action(String result, String queue) {
            this.result = result;
            this.queue = queue;
        }

        public static Action forType(String type) {
            for (Action action : values()) {
                if (action.name().equals(type) || action.result.equals(type)) {
                    return action;
                }
            }
            throw new IllegalArgumentException("Unknown compensation");
        }
    }

    public CompensationMessage {
        Action action = Action.forType(type);
        if (version != 1 || messageId == null || orderId == null || !orderId.equals(correlationId)
                || occurredAt == null || trackId == null || paymentId == null
                || (action == Action.REVOKE_LICENSE) != (licenseId != null)
                || action.result.equals(type) != (requestId != null)) {
            throw new IllegalArgumentException("Invalid compensation");
        }
    }

    public String failureReason() {
        return null;
    }

    @Override
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isCommand() {
        return requestId == null;
    }

    public CompensationMessage confirmed(UUID id) {
        if (!isCommand()) {
            throw new IllegalArgumentException("Expected compensation command");
        }
        return new CompensationMessage(1, Action.valueOf(type).result, id, orderId, Instant.now(),
                orderId, trackId, paymentId, licenseId, messageId);
    }
}
