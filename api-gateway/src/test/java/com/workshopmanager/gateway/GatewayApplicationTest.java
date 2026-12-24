package com.workshopmanager.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.security.oauth2.resourceserver.jwt.authorities-claim-name=workshop_roles", webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayApplicationTest {
    @MockitoBean
    private JwtDecoder decoder;

    @BeforeEach
    void tokens() {
        for (String token : List.of("admin", "mechanic")) {
            Mockito.when(decoder.decode(token)).thenReturn(
                    Jwt.withTokenValue(token)
                            .header("alg", "RS256").subject(token)
                            .claim("workshop_roles", List.of(token.toUpperCase(Locale.ROOT)))
                            .build());
        }
        Mockito.when(decoder.decode("invalid"))
                .thenThrow(new BadJwtException("invalid"));
    }

    @Test
    void rejectsMissingToken() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/customers")).build();
        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(401);
    }

    private static HttpServer upstream, customers;
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) throws IOException {
        customers = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        customers.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(204, -1);
            }
        });
        customers.start();
        registry.add("CUSTOMER_SERVICE_URL", () -> "http://127.0.0.1:" + customers.getAddress().getPort());
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/", exchange -> {
            try (exchange) {
                String echo = exchange.getRequestMethod() + " " + exchange.getRequestURI()
                        + " " + exchange.getRequestHeaders().getFirst("Authorization");
                byte[] body = echo.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        upstream.start();
        registry.add("MONOLITH_URL", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        if (customers != null) customers.stop(0);
        if (upstream != null) upstream.stop(0);
    }

    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", "Bearer admin").build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void forwardsPathQueryAndTokenAndPreservesUpstreamStatus() throws Exception {
        var response = get("/api/vehicles?page=2");
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).isEqualTo("GET /api/vehicles?page=2 Bearer admin");
    }

    @Test
    void routesCustomerCollectionAndDetailsBeforeTheFallback() throws Exception {
        assertThat(get("/api/customers?page=0").statusCode()).isEqualTo(204);
        assertThat(get("/api/customers/42").statusCode()).isEqualTo(204);
    }

    @Test
    void doesNotProxyOtherPaths() throws Exception {
        assertThat(get("/internal").statusCode()).isEqualTo(403);
    }
}
