package com.workshopmanager;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.security.oauth2.resourceserver.jwt.authorities-claim-name=workshop_roles")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryApiTest {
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

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    private static final String URL = "/api/parts";
    private static final String ADMIN = "Bearer admin";

    @BeforeEach
    void seed() {
        jdbc.sql("truncate reservations, stock_receipts, parts").update();
        jdbc.sql("""
                insert into parts (id, name, reference, unit_price, stock_quantity, reserved_quantity, minimum_stock)
                values (50, 'Filter', 'TEST-50', 20, 4, 3, 1)
                """).update();
    }

    @Test
    void replayIsSafeAndFailedReservationRollsBack() throws Exception {
        String body = """
                {"action":"RESERVE","partId":50,"quantity":1,"budget":30}
                """;
        mvc.perform(put("/internal/stock/1/1").header("Authorization", ADMIN).contentType("application/json")
                .content(body.replace("30", "1"))).andExpect(status().isConflict());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put("/internal/stock/1/1").header("Authorization", ADMIN).contentType("application/json")
                    .content(body)).andExpect(status().isOk());
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put("/internal/stock/1/2").header("Authorization", ADMIN).contentType("application/json")
                    .content("{\"action\":\"COMPLETED\",\"quantity\":0}")).andExpect(status().isOk());
        }
        mvc.perform(get(URL + "/50").header("Authorization", ADMIN))
                .andExpect(jsonPath("$.stockQuantity").value(3))
                .andExpect(jsonPath("$.reservedQuantity").value(3));
    }

    @Test
    void mechanicsCanReadAvailabilityButCannotRestock() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).param("search", "test-50").param("lowStock", "true")
                        .header("Authorization", "Bearer mechanic"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].availableQuantity").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mvc.perform(patch(URL + "/50/stock").header("Authorization", "Bearer mechanic")
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void editsPreserveReservationsAndRejectStockOverrides() throws Exception {
        String edit = """
                {"name":"Filter","reference":"TEST-50","unitPrice":25,"minimumStock":2}
                """;
        mvc.perform(put(URL + "/50").header("Authorization", ADMIN).contentType("application/json").content(edit))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reservedQuantity").value(3))
                .andExpect(jsonPath("$.unitPrice").value(25));
        mvc.perform(put(URL + "/50").header("Authorization", ADMIN).contentType("application/json")
                        .content(edit.replace("}", ",\"stockQuantity\":9}")))
                .andExpect(status().isConflict());
        mvc.perform(patch(URL + "/50/stock").header("Authorization", ADMIN)
                        .contentType("application/json").content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentReceiptsAndOrderReservationsPreserveBothChanges() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var receipts = java.util.stream.IntStream.range(0, 2).mapToObj(i -> pool.submit(() -> {
                start.await();
                mvc.perform(patch(URL + "/50/stock").header("Authorization", ADMIN)
                                .contentType("application/json").content("{\"quantity\":2}"))
                        .andExpect(status().isOk());
                return true;
            })).toList();
            var reservation = pool.submit(() -> {
                start.await();
                return jdbc.sql("""
                        update parts set reserved_quantity = reserved_quantity + 1
                        where id = 50 and stock_quantity > reserved_quantity
                        """).update();
            });
            start.countDown();
            for (var receipt : receipts) receipt.get();
            assertThat(reservation.get()).isEqualTo(1);
        }
        mvc.perform(get(URL + "/50").header("Authorization", ADMIN))
                .andExpect(jsonPath("$.stockQuantity").value(8))
                .andExpect(jsonPath("$.reservedQuantity").value(4))
                .andExpect(jsonPath("$.availableQuantity").value(4));
    }
}
