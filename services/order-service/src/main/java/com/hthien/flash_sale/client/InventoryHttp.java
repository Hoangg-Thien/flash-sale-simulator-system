package com.hthien.flash_sale.client;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

@Component
public class InventoryHttp {
    /** Per Inventory node; matches Tomcat's default 200 request threads on both sides. */
    static final int MAX_CONNECTIONS_PER_ROUTE = 200;
    private final List<RestClient> clients;
    private final AtomicInteger next = new AtomicInteger();

    public InventoryHttp(RestClient.Builder builder,
            @Value("${inventory.base-urls:http://localhost:8081}") String urls,
            @Value("${inventory.connect-timeout-ms:500}") int connectMs,
            @Value("${inventory.read-timeout-ms:2000}") int readMs) {
        if (connectMs <= 0 || readMs <= 0) throw new IllegalArgumentException("Positive HTTP timeouts required");
        // HttpURLConnection kept only 5 idle keep-alive connections per host, so 100-200 concurrent
        // purchases kept opening new TCP connections to Inventory. Blocking pooled client instead;
        // read timeout stays a per-read socket timeout. Retries remain only in ReservationClient.
        var pool = PoolingHttpClientConnectionManagerBuilder.create()
            .setMaxConnPerRoute(MAX_CONNECTIONS_PER_ROUTE).setMaxConnTotal(MAX_CONNECTIONS_PER_ROUTE * 4)
            .setDefaultConnectionConfig(ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connectMs))
                .setSocketTimeout(Timeout.ofMilliseconds(readMs))
                .setValidateAfterInactivity(TimeValue.ofSeconds(1)).build())
            .build();
        var http = HttpClients.custom().setConnectionManager(pool).disableAutomaticRetries()
            .evictIdleConnections(TimeValue.ofSeconds(10)).build();
        var factory = new HttpComponentsClientHttpRequestFactory(http);
        factory.setConnectionRequestTimeout(connectMs); // never wait longer for a pooled socket than to open one
        factory.setReadTimeout(readMs);
        clients = Arrays.stream(urls.split(",")).map(String::trim).filter(url -> !url.isEmpty())
            .map(url -> builder.clone().baseUrl(url).requestFactory(factory).build()).toList();
        if (clients.isEmpty()) throw new IllegalArgumentException("Inventory URL required");
    }

    public <T> T exchange(HttpMethod method, String path, Object body, Class<T> type) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Inventory HTTP call inside an Order transaction");
        }
        var request = clients.get(Math.floorMod(next.getAndIncrement(), clients.size())).method(method).uri(path);
        String requestId = MDC.get("requestId");
        if (requestId != null) request.header("X-Request-Id", requestId);
        if (body != null) request.body(body);
        var response = request.retrieve().toEntity(type);
        if (response.getStatusCode().value() != 200) {
            throw new org.springframework.web.client.RestClientException("Unexpected Inventory HTTP status " + response.getStatusCode());
        }
        return response.getBody();
    }
}
