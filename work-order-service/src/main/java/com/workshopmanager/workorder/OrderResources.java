package com.workshopmanager.workorder;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class OrderResources {
    private final RestClient customers;
    private final RestClient inventory;

    public OrderResources(@Value("${CUSTOMER_SERVICE_URL:http://127.0.0.1:8082}") String customerUrl,
                          @Value("${INVENTORY_SERVICE_URL:http://127.0.0.1:8083}") String inventoryUrl) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(4));
        var builder = RestClient.builder().requestFactory(factory).requestInterceptor((request, body, next) -> {
            var auth = (JwtAuthenticationToken) SecurityContextHolder.getContext().getAuthentication();
            request.getHeaders().setBearerAuth(auth.getToken().getTokenValue());
            return next.execute(request, body);
        });
        customers = builder.baseUrl(customerUrl).build();
        inventory = builder.baseUrl(inventoryUrl).build();
    }

    public void keepVehicle(Long id) {
        try {
            customers.put().uri("/internal/vehicles/{id}/history", id).retrieve().toBodilessEntity();
        } catch (RestClientException ex) {
            throw failure(ex);
        }
    }

    record Movement(String action, Long partId, int quantity, BigDecimal budget) {}

    public BigDecimal move(long order, long revision, String action, Long part, int quantity, BigDecimal budget) {
        var movement = new Movement(action, part, quantity, budget);
        for (int attempt = 0; ; attempt++) {
            try {
                return inventory.put().uri("/internal/stock/{order}/{revision}", order, revision)
                        .body(movement).retrieve().body(BigDecimal.class);
            } catch (RestClientException ex) {
                // Both attempts use the same revision, even if the first response was lost.
                if (attempt > 0 || !(ex instanceof ResourceAccessException)) throw failure(ex);
            }
        }
    }

    private ResponseStatusException failure(RestClientException ex) {
        if (ex instanceof HttpClientErrorException client) {
            return new ResponseStatusException(client.getStatusCode(), "Related record missing or unavailable", ex);
        }
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dependent service unavailable", ex);
    }
}
