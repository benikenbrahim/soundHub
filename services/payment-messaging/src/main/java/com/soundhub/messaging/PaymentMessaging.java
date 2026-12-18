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
public class PaymentMessaging {

    public static final String COMMANDS = "soundhub.commands";
    public static final String EVENTS = "soundhub.events";
    public static final String REQUESTS = "payment.requests.v1";
    public static final String RESULTS = "order.payment-results.v1";
    // The existing payment.*.v1 bindings belong to separate queues.
    public static final String REQUEST_KEY = "payment.command.requested.v1";
    public static final String SUCCESS_KEY = "payment.event.succeeded.v1";
    public static final String FAILURE_KEY = "payment.event.failed.v1";
    private static final String DEAD_LETTERS = "soundhub.dlx";

    @Bean
    Declarables paymentTopology() {
        TopicExchange commands = new TopicExchange(COMMANDS);
        TopicExchange events = new TopicExchange(EVENTS);
        DirectExchange deadLetters = new DirectExchange(DEAD_LETTERS);
        Queue requests = workQueue(REQUESTS);
        Queue results = workQueue(RESULTS);
        Queue badRequests = new Queue(REQUESTS + ".dlq");
        Queue badResults = new Queue(RESULTS + ".dlq");

        return new Declarables(commands, events, deadLetters, requests, results, badRequests, badResults,
                BindingBuilder.bind(requests).to(commands).with(REQUEST_KEY),
                BindingBuilder.bind(results).to(events).with(SUCCESS_KEY),
                BindingBuilder.bind(results).to(events).with(FAILURE_KEY),
                BindingBuilder.bind(badRequests).to(deadLetters).with(REQUESTS),
                BindingBuilder.bind(badResults).to(deadLetters).with(RESULTS));
    }

    private Queue workQueue(String name) {
        return QueueBuilder.durable(name).deadLetterExchange(DEAD_LETTERS)
                .deadLetterRoutingKey(name).build();
    }

    @Bean
    PaymentCodec paymentCodec(ObjectMapper mapper) {
        return new PaymentCodec(mapper);
    }

    @Bean
    Outbox outbox(JdbcTemplate jdbc, PaymentCodec codec) {
        return new Outbox(jdbc, codec);
    }

    @Bean
    @ConditionalOnProperty(name = "outbox.enabled", matchIfMissing = true)
    OutboxRelay outboxRelay(JdbcTemplate jdbc, RabbitTemplate rabbit, PaymentCodec codec) {
        return new OutboxRelay(jdbc, rabbit, codec);
    }
}
