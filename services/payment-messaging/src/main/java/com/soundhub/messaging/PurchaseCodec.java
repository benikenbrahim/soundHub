package com.soundhub.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class PurchaseCodec {

    private final ObjectMapper mapper;

    public PurchaseCodec(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String encode(PurchaseMessage message) {
        try {
            return mapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize purchase message", exception);
        }
    }

    public PurchaseMessage read(byte[] body) {
        try {
            var json = mapper.readTree(body);
            return switch (json.path("type").asText()) {
                case PaymentMessage.REQUESTED, PaymentMessage.SUCCEEDED, PaymentMessage.FAILED ->
                        mapper.treeToValue(json, PaymentMessage.class);
                case LicenseMessage.REQUESTED, LicenseMessage.ISSUED, LicenseMessage.FAILED ->
                        mapper.treeToValue(json, LicenseMessage.class);
                default -> mapper.treeToValue(json, CompensationMessage.class);
            };
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid purchase JSON", exception);
        }
    }

    public <T extends PurchaseMessage> T decode(Message message, Class<T> contract, boolean expectRequest) {
        PurchaseMessage purchase = read(message.getBody());
        var properties = message.getMessageProperties();
        if (!contract.isInstance(purchase) || expectRequest != purchase.isCommand()
                || !routingKey(purchase).equals(properties.getReceivedRoutingKey())
                || !purchase.correlationId().toString().equals(properties.getCorrelationId())
                || !purchase.messageId().toString().equals(properties.getMessageId())) {
            throw new IllegalArgumentException("Purchase message does not match its routing or identifiers");
        }
        return contract.cast(purchase);
    }

    public Message toAmqp(PurchaseMessage purchase, String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setMessageId(purchase.messageId().toString())
                .setCorrelationId(purchase.correlationId().toString())
                .setContentType("application/json")
                .setType(purchase.type())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }

    public String routingKey(PurchaseMessage purchase) {
        if (purchase instanceof CompensationMessage compensation) {
            return compensation.isCommand() ? CompensationMessage.Action.valueOf(compensation.type()).queue
                    : PurchaseMessaging.COMPENSATION_RESULTS;
        }
        return switch (purchase.type()) {
            case PaymentMessage.REQUESTED -> PurchaseMessaging.REQUEST_KEY;
            case PaymentMessage.SUCCEEDED -> PurchaseMessaging.SUCCESS_KEY;
            case PaymentMessage.FAILED -> PurchaseMessaging.FAILURE_KEY;
            case LicenseMessage.REQUESTED -> PurchaseMessaging.LICENSE_REQUEST_KEY;
            case LicenseMessage.ISSUED -> PurchaseMessaging.LICENSE_SUCCESS_KEY;
            case LicenseMessage.FAILED -> PurchaseMessaging.LICENSE_FAILURE_KEY;
            default -> throw new IllegalArgumentException("Unknown routing key");
        };
    }
}
