package com.workshopmanager;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DashboardTest {
    @Test
    void aggregatesAuthenticatedSummariesAndNeverInventsTotals() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        var api = new DashboardController(url + "/people", url + "/parts", url + "/repairs");
        var token = Jwt.withTokenValue("demo").header("alg","RS256").subject("admin").build();
        server.createContext("/", exchange -> {
            try (exchange) {
                if (!"Bearer demo".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                String json = switch (exchange.getRequestURI().getPath()) {
                    case "/people/internal/summary" -> "{\"customers\":3,\"vehicles\":4}";
                    case "/parts/internal/summary" -> "{\"lowStockParts\":1}";
                    case "/repairs/internal/summary" -> """
                            {"pendingOrders":4,"inProgressOrders":1,"completedOrders":2,
                             "revenue":47.50,"latestOrders":[{"id":7}]}
                            """;
                    default -> "{}";
                };
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var result = api.dashboard(token);
            assertThat(result.customers()).isEqualTo(3);
            assertThat(result.lowStockParts()).isEqualTo(1);
            assertThat(result.revenue()).isEqualByComparingTo("47.50");
            assertThat(result.latestOrders()).hasSize(1);
        } finally {
            server.stop(0);
        }
        assertThatThrownBy(() -> api.dashboard(token)).isInstanceOf(ResponseStatusException.class);
    }
}
