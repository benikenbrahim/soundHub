package com.soundhub.messaging;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.UUID;

public sealed interface PurchaseMessage permits PaymentMessage, LicenseMessage, CompensationMessage {
    String type();
    UUID messageId();
    UUID correlationId();
    UUID orderId();
    UUID trackId();
    UUID requestId();
    UUID paymentId();
    String failureReason();

    @JsonIgnore
    default boolean isCommand() {
        return PaymentMessage.REQUESTED.equals(type()) || LicenseMessage.REQUESTED.equals(type());
    }
}
