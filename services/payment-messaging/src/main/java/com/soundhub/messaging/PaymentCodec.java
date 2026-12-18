package com.soundhub.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class PaymentCodec {

    private final ObjectMapper mapper;

    public PaymentCodec(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String encode(PaymentMessage message) {
        try {
            return mapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize payment message", exception);
        }
    }

    public PaymentMessage read(byte[] body) {
        try {
            PaymentMessage message = mapper.readValue(body, PaymentMessage.class);
            if (message == null) {
                throw new IllegalArgumentException("Empty payment message");
            }
            return message;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid payment JSON", exception);
        }
    }

    public PaymentMessage decode(Message message, boolean expectRequest) {
        PaymentMessage payment = read(message.getBody());
        var properties = message.getMessageProperties();
        if (expectRequest != PaymentMessage.REQUESTED.equals(payment.type())
                || !routingKey(payment).equals(properties.getReceivedRoutingKey())
                || !payment.correlationId().toString().equals(properties.getCorrelationId())
                || !payment.messageId().toString().equals(properties.getMessageId())) {
            throw new IllegalArgumentException("Payment message does not match its routing or identifiers");
        }
        return payment;
    }

    public Message toAmqp(PaymentMessage payment, String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setMessageId(payment.messageId().toString())
                .setCorrelationId(payment.correlationId().toString())
                .setContentType("application/json")
                .setType(payment.type())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }

    public String routingKey(PaymentMessage payment) {
        return switch (payment.type()) {
            case PaymentMessage.REQUESTED -> PaymentMessaging.REQUEST_KEY;
            case PaymentMessage.SUCCEEDED -> PaymentMessaging.SUCCESS_KEY;
            case PaymentMessage.FAILED -> PaymentMessaging.FAILURE_KEY;
            default -> throw new IllegalArgumentException("Unknown payment message");
        };
    }
}
