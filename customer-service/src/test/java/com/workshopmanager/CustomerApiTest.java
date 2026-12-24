package com.workshopmanager;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.security.oauth2.resourceserver.jwt.authorities-claim-name=workshop_roles")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerApiTest {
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

    private static final String URL = "/api/customers";
    private static final String BODY = """
            {"firstName":"Alex","lastName":"Rivera","email":"a@example.org"}
            """;
    private static HttpServer legacy;

    @Autowired
    MockMvc mvc;

    @DynamicPropertySource
    static void registryStub(DynamicPropertyRegistry registry) throws IOException {
        legacy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        legacy.start();
        legacy.createContext("/api/customers", exchange -> {
            try (exchange) {
                if (!"Bearer admin".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(403, -1);
                } else if (exchange.getRequestMethod().equals("POST")) {
                    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    if (body.contains("Rivera") || body.contains("example.org")) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }
                    byte[] json = "{\"id\":12}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(201, json.length);
                    exchange.getResponseBody().write(json);
                } else {
                    int status = switch (exchange.getRequestURI().getPath()) {
                        case "/api/customers/100" -> 409;
                        case "/api/customers/101" -> 503;
                        default -> 204;
                    };
                    exchange.sendResponseHeaders(status, -1);
                }
            }
        });
        registry.add("monolith.base-url", () -> "http://127.0.0.1:" + legacy.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        if (legacy != null) legacy.stop(0);
    }

    @Test
    void requiresValidIdentityAndRestrictsWrites() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).header("Authorization", "Bearer mechanic").header("X-Role", "ADMIN")
                .contentType("application/json").content(BODY)).andExpect(status().isForbidden());
    }

    @Test
    void preservesCrudSearchAndPaginationContract() throws Exception {
        String location = mvc.perform(post(URL).header("Authorization", "Bearer admin")
                        .contentType("application/json").content(BODY))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        mvc.perform(get(URL).param("search", "rivera").param("sort", "firstName,asc")
                        .header("Authorization", "Bearer mechanic"))
                .andExpect(jsonPath("$.content[0].firstName").value("Alex"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mvc.perform(put(location).header("Authorization", "Bearer admin")
                        .contentType("application/json").content(BODY.replace("Alex", "Sam")))
                .andExpect(jsonPath("$.firstName").value("Sam"));
        mvc.perform(delete(location).header("Authorization", "Bearer admin")).andExpect(status().isNoContent());
        mvc.perform(get(location).header("Authorization", "Bearer admin")).andExpect(status().isNotFound());
    }

    @Test
    @Sql("/customers.sql")
    void rejectsInvalidInputAndDeletionOfVehicleOwners() throws Exception {
        mvc.perform(post(URL).header("Authorization", "Bearer admin").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields").isArray());
        mvc.perform(get(URL).param("sort", "unknown").header("Authorization", "Bearer admin"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(URL + "/100").header("Authorization", "Bearer admin")).andExpect(status().isConflict());
        mvc.perform(get(URL + "/100").header("Authorization", "Bearer admin")).andExpect(status().isOk());
        mvc.perform(delete(URL + "/101").header("Authorization", "Bearer admin"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get(URL + "/101").header("Authorization", "Bearer admin")).andExpect(status().isOk());
    }
}
