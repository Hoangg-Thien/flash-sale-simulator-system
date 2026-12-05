package com.hthien.flash_sale.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class InventoryHttpTest {
    private static final int PARALLEL = 20;
    private final Set<Integer> clientPorts = ConcurrentHashMap.newKeySet();
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private InventoryHttp start(CyclicBarrier barrier, CountDownLatch hold, int readMs) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try (exchange) {
                clientPorts.add(exchange.getRemoteAddress().getPort());
                try {
                    if (barrier != null) barrier.await(5, TimeUnit.SECONDS);
                    if (hold != null) hold.await(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    exchange.sendResponseHeaders(500, -1);
                    return;
                }
                byte[] body = "{\"ok\":true}".getBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        return new InventoryHttp(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), 500, readMs);
    }

    /** HttpURLConnection keeps only 5 idle connections per host, so each burst of 20 reopened ~15 sockets. */
    @Test
    void concurrentBurstsReuseKeepAliveConnections() throws Exception {
        var barrier = new CyclicBarrier(PARALLEL);
        var http = start(barrier, null, 2000);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int round = 0; round < 3; round++) {
                var calls = new ArrayList<Future<JsonNode>>();
                for (int i = 0; i < PARALLEL; i++)
                    calls.add(workers.submit(() -> http.exchange(HttpMethod.GET, "/x", null, JsonNode.class)));
                for (var call : calls) assertThat(call.get(10, TimeUnit.SECONDS).path("ok").asBoolean()).isTrue();
            }
        }
        // 3 bursts of 20 concurrent calls: a pooled client needs ~20 sockets, a 5-connection cache ~50.
        assertThat(clientPorts.size()).isLessThanOrEqualTo(PARALLEL + 5);
    }

    @Test
    void readTimeoutStillSurfacesAsResourceAccessException() throws Exception {
        var hold = new CountDownLatch(1);
        var http = start(null, hold, 300);
        long started = System.nanoTime();
        try {
            assertThatThrownBy(() -> http.exchange(HttpMethod.GET, "/slow", null, JsonNode.class))
                .isInstanceOf(ResourceAccessException.class);
        } finally {
            hold.countDown();
        }
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertThat(elapsedMs).isBetween(250L, 3000L);
    }
}
