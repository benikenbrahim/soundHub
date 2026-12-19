package com.soundhub.order.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PurchaseSagaTest {

    private final UUID orderId = UUID.randomUUID();
    private final UUID trackId = UUID.randomUUID();
    private final UUID paymentRequest = UUID.randomUUID();
    private final UUID paymentId = UUID.randomUUID();
    private final UUID licenseRequest = UUID.randomUUID();

    private final SagaEvent reserved = new SagaEvent(SagaEvent.Type.ORDER_RESERVED,
            UUID.randomUUID(), orderId, trackId, null, null, null, null);
    private final SagaEvent paid = new SagaEvent(SagaEvent.Type.PAYMENT_SUCCEEDED,
            UUID.randomUUID(), orderId, trackId, paymentRequest, paymentId, null, null);

    @Test
    void replayKeepsTheOriginalLicenseRequestAfterADuplicatePayment() {
        PurchaseSaga saga = new PurchaseSaga();
        saga.apply(reserved, paymentRequest);
        saga.apply(paid, licenseRequest);
        assertThat(saga.apply(paid, UUID.randomUUID())).isFalse();

        saga.apply(new SagaEvent(SagaEvent.Type.LICENSE_ISSUED, UUID.randomUUID(),
                orderId, trackId, licenseRequest, paymentId, UUID.randomUUID(), null), null);
        assertThat(saga.status()).isEqualTo(Order.Status.COMPLETED);
        assertThat(saga.version()).isEqualTo(3);
    }

    @Test
    void reusedEventIdWithAnotherOutcomeCannotChangeTheSaga() {
        PurchaseSaga saga = new PurchaseSaga();
        saga.apply(reserved, paymentRequest);
        saga.apply(paid, licenseRequest);
        SagaEvent conflict = new SagaEvent(SagaEvent.Type.PAYMENT_FAILED, paid.eventId(),
                orderId, trackId, paymentRequest, paymentId, null, "Declined");
        assertThatThrownBy(() -> saga.apply(conflict, null)).hasMessageContaining("Event ID reused");
        assertThat(saga.status()).isEqualTo(Order.Status.PAID);
        assertThat(saga.version()).isEqualTo(2);
    }

    @Test
    void historicalPaidOrdersCannotAcceptUnrequestedLicenses() {
        PurchaseSaga saga = new PurchaseSaga();
        saga.apply(reserved, paymentRequest);
        saga.apply(paid, null);
        SagaEvent issued = new SagaEvent(SagaEvent.Type.LICENSE_ISSUED, UUID.randomUUID(),
                orderId, trackId, licenseRequest, paymentId, UUID.randomUUID(), null);
        assertThatThrownBy(() -> saga.apply(issued, null)).hasMessageContaining("License result does not match");
        assertThat(saga.status()).isEqualTo(Order.Status.PAID);
    }

    @Test
    void migratedFailureWithoutReasonRecognizesTheOriginalDelivery() {
        PurchaseSaga saga = new PurchaseSaga();
        saga.apply(reserved, paymentRequest);
        UUID eventId = UUID.randomUUID();
        saga.apply(new SagaEvent(SagaEvent.Type.PAYMENT_FAILED, eventId, orderId, trackId,
                paymentRequest, paymentId, null, null), null);
        SagaEvent original = new SagaEvent(SagaEvent.Type.PAYMENT_FAILED, eventId, orderId, trackId,
                paymentRequest, paymentId, null, "Declined");
        assertThat(saga.apply(original, null)).isFalse();
        assertThat(saga.version()).isEqualTo(2);
    }
}
