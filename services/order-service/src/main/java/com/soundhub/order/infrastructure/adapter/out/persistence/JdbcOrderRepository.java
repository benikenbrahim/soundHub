package com.soundhub.order.infrastructure.adapter.out.persistence;

import com.soundhub.order.application.port.out.OrderRepository;
import com.soundhub.order.domain.model.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;

@Repository
public class JdbcOrderRepository implements OrderRepository {

    private final JdbcTemplate jdbc;

    public JdbcOrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Order order) {
        jdbc.update("INSERT INTO orders (id, track_id, status, created_at) VALUES (?, ?, ?, ?)",
                order.id(), order.trackId(), order.status().name(), Timestamp.from(order.createdAt()));
    }
}
