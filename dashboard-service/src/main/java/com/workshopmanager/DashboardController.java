package com.workshopmanager;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
class DashboardController {
    private final RestClient customers;
    private final RestClient stock;
    private final RestClient orders;

    DashboardController(@Value("${CUSTOMER_SERVICE_URL:http://127.0.0.1:8082}") String customerUrl,
                        @Value("${INVENTORY_SERVICE_URL:http://127.0.0.1:8083}") String inventoryUrl,
                        @Value("${ORDER_SERVICE_URL:http://127.0.0.1:8084}") String orderUrl) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(3));
        var builder = RestClient.builder().requestFactory(factory);
        customers = builder.baseUrl(customerUrl).build();
        stock = builder.baseUrl(inventoryUrl).build();
        orders = builder.baseUrl(orderUrl).build();
    }

    record Directory(long customers, long vehicles) {}
    record Stock(long lowStockParts) {}
    record Repairs(long pendingOrders, long inProgressOrders, long completedOrders,
                   BigDecimal revenue, List<Map<String,Object>> latestOrders) {}
    record Dashboard(long customers, long vehicles, long pendingOrders, long inProgressOrders,
                     long completedOrders, BigDecimal revenue, long lowStockParts,
                     List<Map<String,Object>> latestOrders) {}

    @GetMapping("/api/dashboard")
    Dashboard dashboard(@AuthenticationPrincipal Jwt jwt) {
        var directory = read(customers, jwt, Directory.class);
        var inventory = read(stock, jwt, Stock.class);
        var repairs = read(orders, jwt, Repairs.class);
        return new Dashboard(directory.customers(), directory.vehicles(), repairs.pendingOrders(),
                repairs.inProgressOrders(), repairs.completedOrders(), repairs.revenue(),
                inventory.lowStockParts(), repairs.latestOrders());
    }

    private <T> T read(RestClient client, Jwt jwt, Class<T> type) {
        try {
            var result = client.get().uri("/internal/summary")
                    .headers(h -> h.setBearerAuth(jwt.getTokenValue())).retrieve().body(type);
            if (result == null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            return result;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dashboard unavailable", ex);
        }
    }
}
