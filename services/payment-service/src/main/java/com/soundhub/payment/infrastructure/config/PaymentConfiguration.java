package com.soundhub.payment.infrastructure.config;

import com.soundhub.payment.application.port.in.HandlePaymentRequest;
import com.soundhub.payment.application.port.out.PaymentProcessor;
import com.soundhub.payment.application.port.out.PaymentStore;
import com.soundhub.payment.application.service.PaymentService;
import com.soundhub.payment.domain.PaymentDecision;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PaymentConfiguration {

    @Bean
    PaymentProcessor simulatedProcessor(@Value("${payment.simulate-failure}") boolean decline) {
        return orderId -> decline ? PaymentDecision.DECLINED : PaymentDecision.APPROVED;
    }

    @Bean
    HandlePaymentRequest handlePaymentRequest(PaymentStore store, PaymentProcessor processor) {
        return new PaymentService(store, processor);
    }
}
