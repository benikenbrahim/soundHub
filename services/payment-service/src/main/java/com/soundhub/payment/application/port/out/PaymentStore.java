package com.soundhub.payment.application.port.out;

import com.soundhub.messaging.PaymentMessage;

import java.util.UUID;

public interface PaymentStore {

    boolean claim(UUID paymentId, PaymentMessage request);

    void complete(PaymentMessage result);
}
