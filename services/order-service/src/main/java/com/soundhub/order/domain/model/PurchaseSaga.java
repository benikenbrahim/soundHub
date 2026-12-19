package com.soundhub.order.domain.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PurchaseSaga {

    public enum Compensation { REVOKE_LICENSE, REFUND_PAYMENT, RELEASE_ORDER_RESERVATION }

    private final Map<UUID, SagaEvent> history = new HashMap<>();
    private Order.Status status;
    private String ownerUid;

    public String ownerUid() {
        return ownerUid;
    }

    private UUID orderId;
    private UUID trackId;
    private UUID pendingRequestId;
    private UUID paymentId;
    private UUID paymentRequestId;
    private UUID paymentEventId;
    private UUID licenseId;
    private boolean cancelling;
    private final java.util.ArrayDeque<Compensation> remaining = new java.util.ArrayDeque<>();

    public boolean stopping() {
        return cancelling || status == Order.Status.PAYMENT_FAILED || status == Order.Status.LICENSE_FAILED;
    }

    private boolean canCancel(boolean expired) {
        return status != null && !stopping() && (!expired || status != Order.Status.COMPLETED);
    }

    public SagaEvent cancellation(boolean expired) {
        if (!canCancel(expired)) {
            return null;
        }
        return new SagaEvent(expired ? SagaEvent.Type.RESERVATION_EXPIRED : SagaEvent.Type.CANCELLATION_REQUESTED,
                UUID.randomUUID(), orderId, trackId, null, paymentId, licenseId, null);
    }

    // Replaying a stored event changes only state. It never sends commands.
    public boolean apply(SagaEvent event, UUID nextRequestId) {
        SagaEvent previous = history.get(event.eventId());
        if (previous != null) {
            if (!previous.matches(event)) {
                throw new IllegalArgumentException("Event ID reused with different data");
            }
            return false;
        }

        switch (event.type()) {
            case ORDER_RESERVED -> {
                if (status != null || nextRequestId == null) {
                    throw new IllegalArgumentException("Order must be reserved once before payment");
                }
                ownerUid = event.ownerUid();
                orderId = event.orderId();
                trackId = event.trackId();
                paymentRequestId = nextRequestId;
                status = Order.Status.ACCEPTED;
            }
            case PAYMENT_SUCCEEDED, PAYMENT_FAILED -> {
                if (status != Order.Status.ACCEPTED || !matchesRequest(event) || event.paymentId() == null) {
                    throw new IllegalArgumentException("Payment result does not match an accepted order");
                }
                paymentId = event.paymentId();
                paymentEventId = event.eventId();
                status = event.type() == SagaEvent.Type.PAYMENT_SUCCEEDED
                        ? Order.Status.PAID : Order.Status.PAYMENT_FAILED;
            }
            case LICENSE_ISSUED, LICENSE_FAILED -> {
                boolean issued = event.type() == SagaEvent.Type.LICENSE_ISSUED;
                if (status != Order.Status.PAID || !matchesRequest(event) || !paymentId.equals(event.paymentId())
                        || issued != (event.licenseId() != null)) {
                    throw new IllegalArgumentException("License result does not match a paid order");
                }
                licenseId = event.licenseId();
                status = issued ? Order.Status.COMPLETED : Order.Status.LICENSE_FAILED;
            }
            case CANCELLATION_REQUESTED, RESERVATION_EXPIRED -> {
                if (!canCancel(event.type() == SagaEvent.Type.RESERVATION_EXPIRED)
                        || !orderId.equals(event.orderId()) || !trackId.equals(event.trackId())) {
                    throw new IllegalArgumentException("Order cannot be cancelled");
                }
                cancelling = true;
                // Keep the in-flight request so its late outcome can be compensated.
                nextRequestId = pendingRequestId;
            }
            case LICENSE_REVOKED, PAYMENT_REFUNDED, RESERVATION_RELEASED -> {
                Compensation expected = switch (event.type()) {
                    case LICENSE_REVOKED -> Compensation.REVOKE_LICENSE;
                    case PAYMENT_REFUNDED -> Compensation.REFUND_PAYMENT;
                    default -> Compensation.RELEASE_ORDER_RESERVATION;
                };
                if (remaining.peek() != expected || !orderId.equals(event.orderId())
                        || !trackId.equals(event.trackId()) || !paymentId.equals(event.paymentId())
                        || (expected == Compensation.REVOKE_LICENSE && !licenseId.equals(event.licenseId()))) {
                    throw new IllegalArgumentException("Unexpected compensation result");
                }
                remaining.remove();
                cancelling = true;
                if (remaining.isEmpty()) {
                    status = Order.Status.CANCELLED;
                }
            }
        }
        pendingRequestId = nextRequestId;
        if (stopping() && pendingRequestId == null && remaining.isEmpty() && status != Order.Status.CANCELLED) {
            if (licenseId != null) {
                remaining.add(Compensation.REVOKE_LICENSE);
            }
            if (status != Order.Status.PAYMENT_FAILED) {
                remaining.add(Compensation.REFUND_PAYMENT);
            }
            remaining.add(Compensation.RELEASE_ORDER_RESERVATION);
        }
        history.put(event.eventId(), event);
        return true;
    }

    private boolean matchesRequest(SagaEvent event) {
        return orderId.equals(event.orderId()) && trackId.equals(event.trackId())
                && pendingRequestId != null && pendingRequestId.equals(event.requestId());
    }

    public Order.Status status() {
        return cancelling && status != Order.Status.CANCELLED ? Order.Status.CANCELLING : status;
    }

    public int version() {
        return history.size();
    }

    public record Projection(UUID trackId, Order.Status status, UUID paymentRequestId,
                             UUID paymentId, UUID paymentEventId, UUID licenseId) {}

    public Projection projection() {
        if (status == null) {
            throw new IllegalStateException("Missing reservation event");
        }
        return new Projection(trackId, status(), paymentRequestId, paymentId, paymentEventId, licenseId);
    }

    public List<Compensation> compensations() {
        return List.copyOf(remaining);
    }
}
