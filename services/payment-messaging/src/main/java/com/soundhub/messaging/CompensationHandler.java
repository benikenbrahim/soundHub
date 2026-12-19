package com.soundhub.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class CompensationHandler {

    public interface Target {
        boolean perform(CompensationMessage command);
    }

    private final Inbox inbox;
    private final Outbox outbox;

    public CompensationHandler(Inbox inbox, Outbox outbox) {
        this.inbox = inbox;
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(Message message, CompensationMessage.Action expected, Target target) {
        inbox.receive(message, CompensationMessage.class, true, command -> compensate(command, expected, target));
    }

    private void compensate(CompensationMessage command, CompensationMessage.Action expected, Target target) {
        if (!command.type().equals(expected.name())) {
            throw new IllegalArgumentException("Unexpected compensation command");
        }
        UUID resultId = UUID.nameUUIDFromBytes(("confirmation:" + command.messageId())
                .getBytes(StandardCharsets.UTF_8));
        if (target.perform(command)) {
            outbox.enqueue(command.confirmed(resultId));
        } else if (!outbox.republish(resultId, command.orderId())) {
            throw new IllegalArgumentException("Compensation does not match the original operation");
        }
    }
}
