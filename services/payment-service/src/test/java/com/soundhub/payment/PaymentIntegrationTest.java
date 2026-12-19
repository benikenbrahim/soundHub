package com.soundhub.payment;

import com.soundhub.messaging.CompensationMessage;
import com.soundhub.payment.infrastructure.adapter.in.CompensationListener;

import com.soundhub.messaging.OutboxRelay;
import com.soundhub.messaging.PurchaseCodec;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.payment.application.port.out.PaymentProcessor;
import com.soundhub.payment.domain.PaymentDecision;
import com.soundhub.payment.infrastructure.adapter.in.PaymentRequestListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:payments;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.dynamic=false",
        "outbox.enabled=false"
})
class PaymentIntegrationTest {

    @Autowired private CompensationListener compensations;

    @Test
    @Transactional
    void duplicateCompensationChangesOnlyOneRecordAndPublishesOneConfirmation() {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        listener.receive(delivery(command));
        UUID paymentId = jdbc.queryForObject("SELECT id FROM payments", UUID.class);
        var compensation = new CompensationMessage(1, "REFUND_PAYMENT", UUID.randomUUID(),
                command.orderId(), java.time.Instant.now(), command.orderId(), command.trackId(),
                paymentId, null, null);
        var message = codec.toAmqp(compensation, codec.encode(compensation));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(compensation));
        compensations.receive(message);
        compensations.receive(message);
        assertThat(jdbc.queryForObject("SELECT COUNT(refunded_at) FROM payments", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isEqualTo(2);
    }

    @Test
    @Transactional
    void unknownOperationCannotProduceAConfirmation() {
        UUID id = UUID.randomUUID();
        var compensation = new CompensationMessage(1, "REFUND_PAYMENT", UUID.randomUUID(), id,
                java.time.Instant.now(), id, UUID.randomUUID(), UUID.randomUUID(), null, null);
        var message = codec.toAmqp(compensation, codec.encode(compensation));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(compensation));
        assertThatThrownBy(() -> compensations.receive(message)).hasMessageContaining("does not match");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isZero();
    }

    @Autowired private PaymentRequestListener listener;
    @Autowired private PurchaseCodec codec;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private PaymentProcessor processor;

    private final PaymentMessage command = PaymentMessage.request(UUID.randomUUID(), UUID.randomUUID());

    @ParameterizedTest
    @CsvSource({"APPROVED,SUCCEEDED,PaymentSucceeded", "DECLINED,FAILED,PaymentFailed"})
    @Transactional
    void processesEachOrderOnce(PaymentDecision decision, String status, String type) {
        when(processor.process(command.orderId())).thenReturn(decision);
        listener.receive(delivery(command));
        listener.receive(delivery(command));
        listener.receive(delivery(PaymentMessage.request(command.orderId(), command.trackId())));

        verify(processor).process(command.orderId());
        assertThat(jdbc.queryForObject("SELECT status FROM payments", String.class)).isEqualTo(status);
        String payload = jdbc.queryForObject("SELECT payload FROM payment_outbox", String.class);
        PaymentMessage result = (PaymentMessage) codec.read(payload.getBytes(StandardCharsets.UTF_8));
        assertThat(result.type()).isEqualTo(type);
        assertThat(result.correlationId()).isEqualTo(command.orderId());
        assertThat(result.requestId()).isEqualTo(command.messageId());
        assertThat(result.paymentId()).isEqualTo(jdbc.queryForObject("SELECT id FROM payments", UUID.class));
        assertThat(result.failureReason()).isEqualTo(decision == PaymentDecision.DECLINED ? "Payment declined" : null);
    }

    @Test
    void processingErrorRollsBackTheClaimAndLeavesNoResult() {
        when(processor.process(command.orderId())).thenThrow(new IllegalStateException("temporary error"));
        assertThatThrownBy(() -> listener.receive(delivery(command))).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_inbox", Integer.class)).isZero();
    }

    @Test
    void concurrentDeliveriesCommitOnePaymentAndOneResult() throws Exception {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        CountDownLatch start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Void> consume = () -> {
                start.await();
                listener.receive(delivery(command));
                return null;
            };
            var first = threads.submit(consume);
            var second = threads.submit(consume);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            verify(processor).process(command.orderId());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_inbox", Integer.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments", Integer.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class)).isOne();
        } finally {
            jdbc.update("DELETE FROM payment_outbox WHERE correlation_id = ?", command.orderId());
            jdbc.update("DELETE FROM payments WHERE order_id = ?", command.orderId());
            jdbc.update("DELETE FROM message_inbox WHERE message_id = ?", command.messageId());
        }
    }

    @Test
    @Transactional
    void rejectsReusedMessageIdWithDifferentData() {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        listener.receive(delivery(command));
        var changed = new PaymentMessage(1, command.type(), command.messageId(), command.orderId(),
                command.occurredAt(), command.orderId(), UUID.randomUUID(), null, null, null);
        assertThatThrownBy(() -> listener.receive(delivery(changed)))
                .hasMessageContaining("Message ID reused");
        verify(processor).process(command.orderId());
    }

    @Test
    @Transactional
    void redeliveryReplaysTheOriginalPublishedResult() {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        listener.receive(delivery(command));
        String payload = jdbc.queryForObject("SELECT payload FROM payment_outbox", String.class);
        jdbc.update("UPDATE payment_outbox SET published_at = CURRENT_TIMESTAMP");
        listener.receive(delivery(command));
        assertThat(jdbc.queryForObject("SELECT payload FROM payment_outbox WHERE published_at IS NULL", String.class))
                .isEqualTo(payload);
        verify(processor).process(command.orderId());
    }

    @Test
    void rejectsUnsupportedVersionsAndIncorrectCorrelationIds() {
        String json = codec.encode(command).replace("\"version\":1", "\"version\":2");
        assertThatThrownBy(() -> listener.receive(codec.toAmqp(command, json)))
                .isInstanceOf(IllegalArgumentException.class);
        Message delivery = delivery(command);
        delivery.getMessageProperties().setCorrelationId(UUID.randomUUID().toString());
        assertThatThrownBy(() -> listener.receive(delivery)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(processor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ack", "nack", "unroutable"})
    @Transactional
    void marksOnlyConfirmedAndRoutedEventsAsPublished(String feedback) {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        listener.receive(delivery(command));
        RabbitTemplate broker = mock(RabbitTemplate.class);
        doAnswer(call -> {
            Message sent = call.getArgument(2);
            CorrelationData confirmation = call.getArgument(3);
            if ("unroutable".equals(feedback)) {
                confirmation.setReturned(new ReturnedMessage(sent, 312, "NO_ROUTE", "events", "key"));
            }
            confirmation.getFuture().complete(new CorrelationData.Confirm(!"nack".equals(feedback), null));
            return null;
        }).when(broker).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        new OutboxRelay(jdbc, broker, codec).publishNext();

        int published = jdbc.queryForObject("SELECT COUNT(*) FROM payment_outbox WHERE published_at IS NOT NULL",
                Integer.class);
        assertThat(published).isEqualTo("ack".equals(feedback) ? 1 : 0);
        assertThat(jdbc.queryForObject("SELECT attempts FROM payment_outbox", Integer.class))
                .isEqualTo("ack".equals(feedback) ? 0 : 1);
    }

    @Test
    @Transactional
    void retriesTheSameMessageAfterABrokerOutage() {
        when(processor.process(command.orderId())).thenReturn(PaymentDecision.APPROVED);
        listener.receive(delivery(command));
        String id = jdbc.queryForObject("SELECT message_id FROM payment_outbox", UUID.class).toString();
        RabbitTemplate broker = mock(RabbitTemplate.class);
        doThrow(new IllegalStateException("broker unavailable")).doAnswer(call -> {
            Message sent = call.getArgument(2);
            assertThat(sent.getMessageProperties().getMessageId()).isEqualTo(id);
            CorrelationData confirmation = call.getArgument(3);
            confirmation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(broker).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        OutboxRelay relay = new OutboxRelay(jdbc, broker, codec);
        relay.publishNext();
        assertThat(jdbc.queryForObject("SELECT COUNT(published_at) FROM payment_outbox", Integer.class)).isZero();
        jdbc.update("UPDATE payment_outbox SET next_attempt_at = CURRENT_TIMESTAMP");
        relay.publishNext();
        assertThat(jdbc.queryForObject("SELECT COUNT(published_at) FROM payment_outbox", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT attempts FROM payment_outbox", Integer.class)).isOne();
        verify(processor).process(command.orderId());
    }

    private Message delivery(PaymentMessage request) {
        Message message = codec.toAmqp(request, codec.encode(request));
        message.getMessageProperties().setReceivedRoutingKey(codec.routingKey(request));
        return message;
    }
}
