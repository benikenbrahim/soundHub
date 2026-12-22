package com.soundhub.order.domain.model;

import java.time.Instant;
import java.util.List;

// Keep the payment and compensation facts even after the order reaches CANCELLED.
public record PurchaseHistory(Order order, Instant expiresAt, List<SagaEvent.Type> events) {}
