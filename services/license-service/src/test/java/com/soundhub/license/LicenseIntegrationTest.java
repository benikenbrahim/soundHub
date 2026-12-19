package com.soundhub.license;

import com.soundhub.messaging.CompensationMessage;
import com.soundhub.license.infrastructure.adapter.in.CompensationListener;

import com.soundhub.license.application.port.out.LicenseStore;
import com.soundhub.license.application.service.LicenseService;
import com.soundhub.license.infrastructure.adapter.in.LicenseRequestListener;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.PurchaseCodec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(properties = {
        "SOUNDHUB_INTERNAL_TOKEN=local-test-internal-token-00000000000",
        "spring.datasource.url=jdbc:h2:mem:licenses;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.dynamic=false",
        "license.simulate-failure=false",
        "outbox.enabled=false"
})
class LicenseIntegrationTest {

    @Autowired private CompensationListener compensations;

    @Test
    @Transactional
    void duplicateCompensationChangesOnlyOneRecordAndPublishesOneConfirmation() {
        var request = LicenseMessage.request(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "buyer");
        new LicenseService(store, false).issue(request);
        assertThat(result().ownerUid()).isEqualTo("buyer");
        assertThat(store.hasActiveLicense(request.trackId(), "buyer")).isTrue();
        assertThat(store.hasActiveLicense(request.trackId(), "other")).isFalse();
        assertThat(store.hasActiveLicense(UUID.randomUUID(), "buyer")).isFalse();
        UUID paymentId = request.paymentId();
        var compensation = new CompensationMessage(1, "REVOKE_LICENSE", UUID.randomUUID(),
                request.orderId(), java.time.Instant.now(), request.orderId(), request.trackId(),
                paymentId, result().licenseId(), null);
        var message = codec.toAmqp(compensation, codec.encode(compensation));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(compensation));
        compensations.receive(message);
        compensations.receive(message);
        assertThat(store.hasActiveLicense(request.trackId(), "buyer")).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(revoked_at) FROM license_issuances", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(2);
    }

    @Test
    @Transactional
    void unknownOperationCannotProduceAConfirmation() {
        UUID id = UUID.randomUUID();
        var compensation = new CompensationMessage(1, "REVOKE_LICENSE", UUID.randomUUID(), id,
                java.time.Instant.now(), id, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null);
        var message = codec.toAmqp(compensation, codec.encode(compensation));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(compensation));
        assertThatThrownBy(() -> compensations.receive(message)).hasMessageContaining("does not match");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isZero();
    }

    @Autowired private LicenseRequestListener listener;
    @Autowired private LicenseStore store;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private PurchaseCodec codec;

    private final LicenseMessage request = LicenseMessage.request(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    @Test
    @Transactional
    void duplicateDeliveryIssuesOneLicenseAndOneCorrelatedEvent() {
        var message = codec.toAmqp(request, codec.encode(request));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(request));
        listener.receive(message);
        listener.receive(message);

        LicenseMessage result = result();
        assertThat(result.ownerUid()).isNull();
        assertThat(store.hasActiveLicense(request.trackId(), "buyer")).isFalse();
        assertThat(result.type()).isEqualTo(LicenseMessage.ISSUED);
        assertThat(result.correlationId()).isEqualTo(request.orderId());
        assertThat(result.requestId()).isEqualTo(request.messageId());
        assertThat(result.paymentId()).isEqualTo(request.paymentId());
        assertThat(result.licenseId()).isNotNull()
                .isEqualTo(jdbc.queryForObject("SELECT license_id FROM license_issuances", UUID.class));
    }

    @Test
    @Transactional
    void failureIsRecordedOnceWithoutIssuingALicense() {
        new LicenseService(store, true).issue(request);
        new LicenseService(store, false).issue(request);
        LicenseMessage result = result();
        assertThat(result.type()).isEqualTo(LicenseMessage.FAILED);
        assertThat(result.licenseId()).isNull();
        assertThat(result.failureReason()).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT COUNT(license_id) FROM license_issuances", Integer.class)).isZero();
    }

    @Test
    @Transactional
    void rejectsASecondOrderUsingTheSamePayment() {
        LicenseService licenses = new LicenseService(store, false);
        licenses.issue(request);
        LicenseMessage other = LicenseMessage.request(UUID.randomUUID(), request.trackId(), request.paymentId());
        assertThatThrownBy(() -> licenses.issue(other)).hasMessageContaining("Conflicting license request");
        assertThat(result().orderId()).isEqualTo(request.orderId());
    }

    @Test
    void outboxFailureRollsBackLicenseIssuance() {
        var message = codec.toAmqp(request, codec.encode(request));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(request));
        doThrow(new IllegalStateException("cannot encode message")).when(codec)
                .encode(org.mockito.ArgumentMatchers.argThat(value -> LicenseMessage.ISSUED.equals(value.type())));
        assertThatThrownBy(() -> listener.receive(message))
                .hasMessageContaining("cannot encode message");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_inbox", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM license_issuances", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isZero();
    }

    private LicenseMessage result() {
        String payload = jdbc.queryForObject("SELECT payload FROM payment_outbox", String.class);
        return (LicenseMessage) codec.read(payload.getBytes(StandardCharsets.UTF_8));
    }
}
