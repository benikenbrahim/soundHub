package com.soundhub.payment.application.port.in;

import com.soundhub.messaging.PaymentMessage;

public interface HandlePaymentRequest {

    void handle(PaymentMessage request);
}
