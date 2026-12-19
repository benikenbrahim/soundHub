package com.soundhub.order.infrastructure.adapter.in;

import com.soundhub.messaging.CompensationHandler;
import com.soundhub.messaging.CompensationMessage;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CompensationListener {
    private final CompensationHandler handler;
    private final CompensationHandler.Target target;

    public CompensationListener(CompensationHandler handler, CompensationHandler.Target target) {
        this.handler = handler;
        this.target = target;
    }

    @Transactional
    @RabbitListener(queues = "reservation.releases.v1")
    public void receive(Message message) {
        handler.handle(message, CompensationMessage.Action.RELEASE_ORDER_RESERVATION, target);
    }
}
