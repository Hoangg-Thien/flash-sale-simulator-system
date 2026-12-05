package com.hthien.flash_sale.service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import com.hthien.flash_sale.client.ReservationClient;
import com.hthien.flash_sale.client.ReservationClient.Command;
import com.hthien.flash_sale.client.ReservationClient.State;
import com.hthien.flash_sale.dto.request.CreateOrderRequest;
import com.hthien.flash_sale.dto.response.OrderItemResponse;
import com.hthien.flash_sale.dto.response.OrderResponse;
import com.hthien.flash_sale.enums.LockMode;
import com.hthien.flash_sale.enums.OrderStatus;
import com.hthien.flash_sale.exception.ProductNotFoundException;
import com.hthien.flash_sale.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class OrderService {
    public record Purchase(OrderResponse order, boolean created) {}
    /** {@code draft} is the new order exactly as committed (PENDING); null on replays. */
    private record Claim(long id, boolean created, OrderResponse draft) {}
    private record Finished(OrderStatus status, Instant completedAt, Long latencyMs, String errorMessage) {}
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final OrderRepository orders;
    private final ReservationClient inventory;
    @Value("${orders.reconcile-age-ms:5000}") private long reconcileAge;
    @Value("${orders.cancel-age-ms:60000}") private long cancelAge;
    @Value("${inventory.lock-mode:ATOMIC}") private String mode;

    public OrderResponse createOrder(CreateOrderRequest request, String key) {
        return purchase(request, key).order();
    }

    public Purchase purchase(CreateOrderRequest request, String key) {
        if (key == null || key.isBlank() || key.length() > 64)
            throw new IllegalArgumentException("Idempotency-Key must contain 1 to 64 characters");
        Claim claim = tx.execute(status -> claim(request, key));
        if (claim.created()) {
            var command = new Command(claim.id(), request.getProductId(), request.getQuantity());
            var finished = finish(claim.id(), inventory.reserve(command), false);
            // This request moved its own order to a terminal state: every field of the reply is known,
            // so skip the read-back transaction. Anything else (still PENDING, or another writer got
            // there first) is answered from the database as before.
            if (finished != null) {
                var reply = claim.draft();
                reply.setOrderStatus(finished.status());
                reply.setCompletedAt(finished.completedAt());
                reply.setLatencyMs(finished.latencyMs());
                reply.setErrorMessage(finished.errorMessage());
                return new Purchase(reply, true);
            }
        }
        return new Purchase(get(claim.id()), claim.created());
    }

    private Claim claim(CreateOrderRequest request, String key) {
        if (request.getLockMode() != null && !mode.equalsIgnoreCase(request.getLockMode())) {
            // Replays are judged against the stored order first (409 on a payload conflict), as before.
            var existing = orders.findByIdempotencyKey(key);
            if (existing.isPresent()) return replay(request, existing.get());
            throw new IllegalArgumentException("Inventory lock mode is configured per deployment");
        }
        // Insert first: a new key costs one statement; only a replay reads the existing order. NOT EXISTS
        // keeps replays from drawing (and wasting) an order id, as the old SELECT-first path did.
        var created = jdbc.sql("""
            WITH p AS (SELECT id,name FROM products WHERE id=? AND pending_initial_stock IS NULL),
            o AS (
                INSERT INTO orders(product_id,order_status,idempotency_key,lock_mode,requested_at,next_attempt_at)
                SELECT id,'PENDING',?,?,now(),now() + ? * interval '1 millisecond' FROM p
                WHERE NOT EXISTS (SELECT 1 FROM orders WHERE idempotency_key=?)
                ON CONFLICT (idempotency_key) WHERE idempotency_key IS NOT NULL DO NOTHING
                RETURNING id,product_id,lock_mode,requested_at)
            SELECT o.id,o.product_id,o.lock_mode,o.requested_at,p.name FROM o JOIN p ON p.id=o.product_id
            """).params(request.getProductId(), key, mode, reconcileAge, key)
            .query((rs, n) -> OrderResponse.builder().id(rs.getLong("id")).productId(rs.getLong("product_id"))
                .productName(rs.getString("name")).orderStatus(OrderStatus.PENDING)
                .lockMode(LockMode.valueOf(rs.getString("lock_mode")).name()).idempotencyKey(key)
                .requestedAt(instant(rs, "requested_at")).build())
            .list();
        if (created.isEmpty()) {
            var winner = orders.findByIdempotencyKey(key);
            if (winner.isPresent()) return replay(request, winner.get());
            if (jdbc.sql("SELECT id FROM products WHERE id=?").param(request.getProductId()).query(Long.class).optional().isEmpty())
                throw new ProductNotFoundException(request.getProductId());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stock initialization pending");
        }
        var draft = created.getFirst();
        draft.setItems(jdbc.sql("""
            INSERT INTO order_items(order_id,product_id,quantity,unit_price)
            SELECT ?,id,?,price FROM products WHERE id=?
            RETURNING id,product_id,quantity,unit_price
            """).params(draft.getId(), request.getQuantity(), request.getProductId())
            .query((rs, n) -> {
                BigDecimal price = rs.getBigDecimal("unit_price");
                int quantity = rs.getInt("quantity");
                return OrderItemResponse.builder().id(rs.getLong("id")).productId(rs.getLong("product_id"))
                    .productName(draft.getProductName()).quantity(quantity).unitPrice(price)
                    .totalPrice(price.multiply(BigDecimal.valueOf(quantity))).build();
            }).list());
        return new Claim(draft.getId(), true, draft);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private Claim replay(CreateOrderRequest request, com.hthien.flash_sale.entity.Order order) {
        if ((request.getLockMode() != null && !order.getLockMode().name().equalsIgnoreCase(request.getLockMode()))
                || !order.getProduct().getId().equals(request.getProductId()) || order.getItems().size() != 1
                || !order.getItems().getFirst().getQuantity().equals(request.getQuantity()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key already used with another payload");
        return new Claim(order.getId(), false, null);
    }

    public OrderResponse get(long id) {
        return tx.execute(s -> OrderResponse.from(orders.findById(id).orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"))));
    }

    /** Returns the terminal row this call wrote, or null when it wrote nothing. */
    private Finished finish(long id, State state, boolean cancelling) {
        OrderStatus terminal;
        if (state == State.RESERVED && !cancelling) terminal = OrderStatus.CONFIRMED;
        else if (state == State.REJECTED || state == State.RELEASED) terminal = OrderStatus.REJECTED;
        else return null;
        String reason = state == State.RELEASED ? "CANCELLED" : "RESERVATION_REJECTED";
        return jdbc.sql("""
            UPDATE orders SET order_status=?, completed_at=now(),
                latency_ms=(extract(epoch FROM now()-requested_at)*1000)::bigint,
                error_message=CASE WHEN ? THEN NULL ELSE ? END
            WHERE id=? AND order_status='PENDING' AND cancel_requested=?
            RETURNING order_status,completed_at,latency_ms,error_message
            """).params(terminal.name(), terminal == OrderStatus.CONFIRMED, reason, id, cancelling)
            .query((rs, n) -> new Finished(OrderStatus.valueOf(rs.getString("order_status")),
                instant(rs, "completed_at"), rs.getObject("latency_ms", Long.class), rs.getString("error_message")))
            .optional().orElse(null);
    }

    @Scheduled(fixedDelayString = "${orders.reconcile-delay-ms:1000}")
    public void reconcile() {
        List<Long> ids = jdbc.sql("""
            SELECT id FROM orders WHERE order_status='PENDING' AND next_attempt_at <= now()
              AND requested_at <= now() - ? * interval '1 millisecond'
            ORDER BY next_attempt_at,id LIMIT 32
            """).param(reconcileAge).query(Long.class).list();
        for (long id : ids) reconcile(id);
    }

    private void reconcile(long id) {
        // Autocommit the cancellation fence before any remote side effect.
        var flags = jdbc.sql("""
            UPDATE orders SET cancel_requested=cancel_requested OR requested_at <= now() - ? * interval '1 millisecond',
                next_attempt_at=now() + ? * interval '1 millisecond'
            WHERE id=? AND order_status='PENDING' AND next_attempt_at<=now() RETURNING cancel_requested
            """).params(cancelAge, Math.max(1, reconcileAge), id).query(Boolean.class).list();
        if (flags.isEmpty()) return;
        var item = get(id).getItems().getFirst();
        var command = new Command(id, item.getProductId(), item.getQuantity());
        boolean cancelling = flags.getFirst();
        State state = cancelling ? inventory.release(command) : inventory.query(command);
        if (!cancelling && state == State.MISSING) state = inventory.reserve(command);
        finish(id, state, cancelling);
    }
}
