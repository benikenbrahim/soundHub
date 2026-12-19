package com.soundhub.order;

import com.soundhub.access.ServiceAccess;
import com.soundhub.messaging.PurchaseMessaging;
import com.soundhub.order.infrastructure.adapter.out.persistence.OrderProjectionRebuilder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({PurchaseMessaging.class, ServiceAccess.class})
public class OrderServiceApplication {

    public static void main(String[] args) {
        if (args.length == 1 && "--rebuild-orders".equals(args[0])) {
            try (var context = SpringApplication.run(OrderServiceApplication.class,
                    "--spring.main.web-application-type=none",
                    "--spring.rabbitmq.listener.simple.auto-startup=false",
                    "--spring.rabbitmq.dynamic=false", "--outbox.enabled=false", "--notifications.enabled=false")) {
                int count = context.getBean(OrderProjectionRebuilder.class).rebuild();
                System.out.println("Rebuilt order projections: " + count);
            }
            return;
        }
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
