package com.soundhub.payment.application.port.out;

import com.soundhub.payment.domain.PaymentDecision;

import java.util.UUID;

public interface PaymentProcessor {

    PaymentDecision process(UUID orderId);
}
