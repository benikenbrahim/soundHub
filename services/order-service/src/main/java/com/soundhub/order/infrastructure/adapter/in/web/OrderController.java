package com.soundhub.order.infrastructure.adapter.in.web;

import com.soundhub.order.application.port.in.ArtistSales;
import com.soundhub.order.application.port.in.CreateOrderUseCase;
import com.soundhub.order.application.port.in.PurchaseUseCase;
import com.soundhub.order.domain.model.Order;
import com.soundhub.order.domain.model.PurchaseHistory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final ArtistSales sales;
    private final CreateOrderUseCase createOrder;
    private final PurchaseUseCase purchases;

    public OrderController(CreateOrderUseCase createOrder, PurchaseUseCase purchases, ArtistSales sales) {
        this.sales = sales;
        this.createOrder = createOrder;
        this.purchases = purchases;
    }

    @GetMapping(params = "scope=studio")
    public ResponseEntity<List<ArtistSales.Sale>> artistSales(@RequestHeader("X-SoundHub-Uid") String uid,
                                                              @RequestHeader("X-SoundHub-Role") String role) {
        if (!"ARTIST".equals(role)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(sales.forArtist(uid));
    }

    @GetMapping
    public ResponseEntity<List<PurchaseHistory>> history(@RequestHeader("X-SoundHub-Uid") String uid) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(purchases.history(uid));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> get(@PathVariable UUID id) {
        return ResponseEntity.of(purchases.findOrder(id));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<Order> cancel(@PathVariable UUID id) {
        var result = purchases.cancel(id, false);
        if (result.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Order order = result.get();
        return switch (order.status()) {
            case CANCELLED -> ResponseEntity.ok(order);
            case CANCELLING, PAYMENT_FAILED, LICENSE_FAILED -> ResponseEntity.accepted().body(order);
            default -> ResponseEntity.status(HttpStatus.CONFLICT).body(order);
        };
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Order create(@RequestHeader("X-SoundHub-Uid") String uid,
                        @RequestHeader(value = "Idempotency-Key", required = false) UUID checkoutKey,
                        @Valid @RequestBody CreateOrderRequest request) {
        return createOrder.createOrder(request.trackId(), uid, checkoutKey);
    }

    public record CreateOrderRequest(@NotNull UUID trackId,
                                     @Pattern(regexp = "PERSONAL") String offer) {
    }
}
