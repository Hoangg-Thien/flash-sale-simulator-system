package com.hthien.flash_sale.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hthien.flash_sale.FlashSaleApplication;
import com.hthien.flash_sale.service.OrderService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Two Order processes share one order_db (the benchmark's order-a/order-b). Both reconcilers sweep the same
 * PENDING backlog at once; the claim UPDATE (... AND next_attempt_at<=now() RETURNING) must hand each order
 * to exactly one of them per attempt window, so Inventory sees one lookup and one reserve per order.
 */
@Testcontainers
class TwoOrderInstancesReconcileIntegrationTest {
    static final int ORDERS = 64;
    @Container static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17.9");
    static final ObjectMapper json = new ObjectMapper();
    static final Map<Long, AtomicInteger> lookups = new ConcurrentHashMap<>();
    static final Map<Long, AtomicInteger> reserves = new ConcurrentHashMap<>();
    static final List<ConfigurableApplicationContext> apps = new ArrayList<>();
    static HttpServer server;

    @BeforeAll
    static void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/reservations", TwoOrderInstancesReconcileIntegrationTest::inventory);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        for (String instance : List.of("order-a", "order-b")) {
            apps.add(SpringApplication.run(FlashSaleApplication.class,
                "--server.port=0", "--spring.datasource.url=" + db.getJdbcUrl(),
                "--spring.datasource.username=" + db.getUsername(), "--spring.datasource.password=" + db.getPassword(),
                "--inventory.base-urls=http://127.0.0.1:" + server.getAddress().getPort(),
                "--inventory.connect-timeout-ms=500", "--inventory.read-timeout-ms=5000", "--inventory.retries=0",
                // Long attempt window: a second claim inside this test can only come from a broken fence.
                "--orders.reconcile-age-ms=60000", "--orders.cancel-age-ms=600000",
                "--orders.reconcile-delay-ms=3600000", "--app.instance-id=" + instance,
                "--spring.jpa.show-sql=false", "--logging.level.root=WARN"));
        }
    }

    @AfterAll
    static void close() {
        apps.forEach(ConfigurableApplicationContext::close);
        if (server != null) server.stop(0);
    }

    @Test
    void concurrentReconcilersOnTwoInstancesProcessEachOrderOnce() throws Exception {
        execute("TRUNCATE products RESTART IDENTITY CASCADE");
        execute("INSERT INTO products(name,price) VALUES ('phone',10)");
        // Backlog of PENDING orders whose first purchase attempt never reached Inventory.
        execute("""
            INSERT INTO orders(product_id,order_status,idempotency_key,lock_mode,requested_at,next_attempt_at)
            SELECT 1,'PENDING','stuck-'||i,'ATOMIC',now()-interval '2 minutes',now()-interval '2 minutes'
            FROM generate_series(1,%d) i
            """.formatted(ORDERS));
        execute("INSERT INTO order_items(order_id,product_id,quantity,unit_price) SELECT id,1,1,10 FROM orders");

        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var sweeps = new ArrayList<Future<?>>();
            for (var app : apps) {
                var service = app.getBean(OrderService.class);
                for (int t = 0; t < 4; t++) {
                    sweeps.add(workers.submit(() -> {
                        start.await();
                        for (int round = 0; round < 4; round++) service.reconcile();
                        return null;
                    }));
                }
            }
            start.countDown();
            for (var sweep : sweeps) sweep.get(60, TimeUnit.SECONDS);
        }

        assertThat(query("SELECT count(*) FROM orders WHERE order_status='CONFIRMED'")).isEqualTo(String.valueOf(ORDERS));
        assertThat(lookups).hasSize(ORDERS);
        assertThat(lookups.values()).allSatisfy(n -> assertThat(n.get()).as("Inventory lookups per order").isEqualTo(1));
        assertThat(reserves.values()).allSatisfy(n -> assertThat(n.get()).as("reserve calls per order").isEqualTo(1));
        assertThat(reserves).hasSize(ORDERS);
    }

    /** GET → 404 (never reserved), POST reserve → RESERVED. Slow enough that sweeps overlap in time. */
    static void inventory(HttpExchange exchange) throws IOException {
        try (exchange) {
            try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            String path = exchange.getRequestURI().getPath();
            if (exchange.getRequestMethod().equals("GET")) {
                long id = Long.parseLong(path.substring(path.lastIndexOf('/') + 1));
                lookups.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            var request = json.readTree(exchange.getRequestBody());
            long id = request.get("orderId").asLong();
            reserves.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
            byte[] body = json.writeValueAsBytes(Map.of("orderId", id, "productId", request.get("productId").asLong(),
                "quantity", request.get("quantity").asInt(), "status", "RESERVED"));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static void execute(String sql) throws Exception {
        try (var conn = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
             var stmt = conn.createStatement()) { stmt.execute(sql); }
    }

    private static String query(String sql) throws Exception {
        try (var conn = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
             var stmt = conn.createStatement(); var rows = stmt.executeQuery(sql)) {
            assertThat(rows.next()).isTrue();
            return rows.getString(1);
        }
    }
}
