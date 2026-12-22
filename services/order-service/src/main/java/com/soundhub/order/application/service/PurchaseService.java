package com.soundhub.order.application.service;

import com.soundhub.messaging.CompensationMessage;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.messaging.PurchaseMessage;
import com.soundhub.order.application.port.in.PurchaseUseCase;
import com.soundhub.order.application.port.out.PurchaseStore;
import com.soundhub.order.domain.model.Order;
import com.soundhub.order.domain.model.PurchaseHistory;
import com.soundhub.order.domain.model.PurchaseSaga;
import com.soundhub.order.domain.model.SagaEvent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class PurchaseService implements PurchaseUseCase {

    private final PurchaseStore orders;

    public PurchaseService(PurchaseStore orders) {
        this.orders = orders;
    }

    @Override
    public void recordResult(PurchaseMessage result) {
        SagaEvent.Type type = switch (result.type()) {
            case PaymentMessage.SUCCEEDED -> SagaEvent.Type.PAYMENT_SUCCEEDED;
            case PaymentMessage.FAILED -> SagaEvent.Type.PAYMENT_FAILED;
            case LicenseMessage.ISSUED -> SagaEvent.Type.LICENSE_ISSUED;
            case LicenseMessage.FAILED -> SagaEvent.Type.LICENSE_FAILED;
            case "LicenseRevoked" -> SagaEvent.Type.LICENSE_REVOKED;
            case "PaymentRefunded" -> SagaEvent.Type.PAYMENT_REFUNDED;
            case "ReservationReleased" -> SagaEvent.Type.RESERVATION_RELEASED;
            default -> throw new IllegalArgumentException("Expected a purchase result");
        };
        UUID licenseId = result instanceof LicenseMessage license ? license.licenseId()
                : result instanceof CompensationMessage confirmation ? confirmation.licenseId() : null;
        SagaEvent event = new SagaEvent(type, result.messageId(), result.orderId(), result.trackId(),
                result.requestId(), result.paymentId(), licenseId, result.failureReason(),
                result instanceof LicenseMessage license ? license.ownerUid() : null);

        PurchaseSaga saga = orders.loadForUpdate(result.orderId());
        if (result instanceof LicenseMessage && !java.util.Objects.equals(event.ownerUid(), saga.ownerUid())) {
            throw new IllegalArgumentException("License result does not match order owner");
        }
        if (orders.expired(result.orderId())) {
            requestCancellation(saga, true);
        }
        LicenseMessage next = type == SagaEvent.Type.PAYMENT_SUCCEEDED && !saga.stopping()
                ? LicenseMessage.request(result.orderId(), result.trackId(), result.paymentId(), saga.ownerUid()) : null;
        if (saga.apply(event, next == null ? null : next.messageId())) {
            orders.append(saga, event, next);
        }
    }

    @Override
    public Optional<Order> cancel(UUID id, boolean expired) {
        if (orders.findById(id).isEmpty()) {
            return Optional.empty();
        }
        PurchaseSaga saga = orders.loadForUpdate(id);
        if (!expired || orders.expired(id)) {
            requestCancellation(saga, expired);
        }
        return orders.findById(id);
    }

    private void requestCancellation(PurchaseSaga saga, boolean expired) {
        SagaEvent event = saga.cancellation(expired);
        if (event != null) {
            saga.apply(event, null);
            orders.append(saga, event, null);
        }
    }

    @Override
    public List<PurchaseHistory> history(String ownerUid) {
        return orders.history(ownerUid);
    }

    @Override
    public Optional<Order> findOrder(UUID id) {
        return orders.findById(id);
    }
}
