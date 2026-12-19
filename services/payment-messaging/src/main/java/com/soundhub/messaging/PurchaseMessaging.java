package com.soundhub.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class PurchaseMessaging {

    public static final String COMMANDS = "soundhub.commands";
    public static final String EVENTS = "soundhub.events";
    public static final String REQUESTS = "payment.requests.v1";
    public static final String RESULTS = "order.payment-results.v1";
    // The existing payment.*.v1 bindings belong to separate queues.
    public static final String REQUEST_KEY = "payment.command.requested.v1";
    public static final String SUCCESS_KEY = "payment.event.succeeded.v1";
    public static final String FAILURE_KEY = "payment.event.failed.v1";
    public static final String LICENSE_REQUESTS = "license.requests.v1";
    public static final String LICENSE_RESULTS = "order.license-results.v1";
    public static final String LICENSE_REQUEST_KEY = "license.command.requested.v1";
    public static final String LICENSE_SUCCESS_KEY = "license.event.issued.v1";
    public static final String LICENSE_FAILURE_KEY = "license.event.failed.v1";
    private static final String DEAD_LETTERS = "soundhub.dlx";

    @Bean
    Declarables paymentTopology() {
        return topology(REQUESTS, RESULTS, REQUEST_KEY, SUCCESS_KEY, FAILURE_KEY);
    }

    @Bean
    Declarables licenseTopology() {
        return topology(LICENSE_REQUESTS, LICENSE_RESULTS, LICENSE_REQUEST_KEY, LICENSE_SUCCESS_KEY, LICENSE_FAILURE_KEY);
    }

    private Declarables topology(String requestQueue, String resultQueue, String requestKey,
                                 String successKey, String failureKey) {
        TopicExchange commands = new TopicExchange(COMMANDS);
        TopicExchange events = new TopicExchange(EVENTS);
        DirectExchange deadLetters = new DirectExchange(DEAD_LETTERS);
        Queue requests = workQueue(requestQueue);
        Queue results = workQueue(resultQueue);
        Queue badRequests = new Queue(requestQueue + ".dlq");
        Queue badResults = new Queue(resultQueue + ".dlq");

        return new Declarables(commands, events, deadLetters, requests, results, badRequests, badResults,
                BindingBuilder.bind(requests).to(commands).with(requestKey),
                BindingBuilder.bind(results).to(events).with(successKey),
                BindingBuilder.bind(results).to(events).with(failureKey),
                BindingBuilder.bind(badRequests).to(deadLetters).with(requestQueue),
                BindingBuilder.bind(badResults).to(deadLetters).with(resultQueue));
    }

    public static final String COMPENSATION_RESULTS = "purchase.compensation-results.v1";

    @Bean
    Inbox inbox(JdbcTemplate jdbc, PurchaseCodec codec, Outbox outbox) {
        return new Inbox(jdbc, codec, outbox);
    }

    @Bean
    CompensationHandler compensationHandler(Inbox inbox, Outbox outbox) {
        return new CompensationHandler(inbox, outbox);
    }

    @Bean
    Declarables compensationTopology() {
        var declarations = new java.util.ArrayList<org.springframework.amqp.core.Declarable>();
        var commands = new TopicExchange(COMMANDS);
        var events = new TopicExchange(EVENTS);
        var dead = new DirectExchange(DEAD_LETTERS);
        for (String name : java.util.List.of("license.command.revocations.v1", "payment.command.refunds.v1",
                "reservation.releases.v1", COMPENSATION_RESULTS)) {
            Queue queue = workQueue(name);
            Queue failed = new Queue(name + ".dlq");
            var exchange = name.equals(COMPENSATION_RESULTS) ? events : commands;
            declarations.add(queue);
            declarations.add(failed);
            declarations.add(BindingBuilder.bind(queue).to(exchange).with(name));
            declarations.add(BindingBuilder.bind(failed).to(dead).with(name));
        }
        return new Declarables(declarations);
    }

    private Queue workQueue(String name) {
        return QueueBuilder.durable(name).deadLetterExchange(DEAD_LETTERS)
                .deadLetterRoutingKey(name).build();
    }

    @Bean
    PurchaseCodec purchaseCodec(ObjectMapper mapper) {
        return new PurchaseCodec(mapper);
    }

    @Bean
    Outbox outbox(JdbcTemplate jdbc, PurchaseCodec codec) {
        return new Outbox(jdbc, codec);
    }

    @Bean
    @ConditionalOnProperty(name = "outbox.enabled", matchIfMissing = true)
    OutboxRelay outboxRelay(JdbcTemplate jdbc, RabbitTemplate rabbit, PurchaseCodec codec) {
        return new OutboxRelay(jdbc, rabbit, codec);
    }
}
