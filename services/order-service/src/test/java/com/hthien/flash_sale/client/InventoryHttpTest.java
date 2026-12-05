package com.hthien.flash_sale.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** Timeout semantics the fault-injection scenarios rely on. */
class InventoryHttpTest {
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private InventoryHttp start(CountDownLatch hold, int readMs) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try (exchange) {
                try {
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

    @Test
    void readTimeoutStillSurfacesAsResourceAccessException() throws Exception {
        var hold = new CountDownLatch(1);
        var http = start(hold, 300);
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
