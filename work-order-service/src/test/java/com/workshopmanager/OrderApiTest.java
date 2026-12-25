package com.workshopmanager;

import java.util.List;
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
class OrderApiTest {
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

    private static final String URL = "/api/work-orders";
    private static final String MECHANIC = "Bearer mechanic";

    private static final String LINE = """
            {"partId":10,"quantity":1}
            """;

    @BeforeEach
    void seed() {
        jdbc.sql("truncate work_order_parts, work_orders, parts").update();
        jdbc.sql("insert into parts (id,name,reference,unit_price,stock_quantity) values (10,'Oil','OIL',12.50,1)").update();
    }

    private String create(String labor) throws Exception {
        return mvc.perform(post(URL).header("Authorization", MECHANIC).contentType("application/json")
                .content("""
                        {"vehicleId":1,"description":"Oil change","laborCost":%s}
                        """.formatted(labor)))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
    }

    private void stock(int onHand, int reserved) {
        assertThat(jdbc.sql("select stock_quantity from parts where id=10").query(Integer.class).single()).isEqualTo(onHand);
        assertThat(jdbc.sql("select reserved_quantity from parts where id=10").query(Integer.class).single()).isEqualTo(reserved);
    }

    private void transition(String url, String next, int expected) throws Exception {
        mvc.perform(patch(url + "/status").header("Authorization", MECHANIC).contentType("application/json")
                .content("{\"status\":\"" + next + "\"}")).andExpect(status().is(expected));
    }

    @Test
    void keepsSnapshotAndConsumesOnlyOnce() throws Exception {
        String url = create("20");
        mvc.perform(post(url + "/parts").header("Authorization", MECHANIC).contentType("application/json").content(LINE))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCost").value(32.5));
        stock(1,1);
        jdbc.sql("update parts set unit_price=99 where id=10").update();
        transition(url, "COMPLETED", 409);
        transition(url, "IN_PROGRESS", 200);
        transition(url, "COMPLETED", 200);
        transition(url, "COMPLETED", 409);
        mvc.perform(get(url).header("Authorization", "Bearer admin"))
                .andExpect(jsonPath("$.parts[0].unitPrice").value(12.5))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        stock(0,0);
    }

    @Test
    void removesAndCancelsWithoutConsuming() throws Exception {
        String url = create("0");
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(url + "/parts").header("Authorization", MECHANIC).contentType("application/json").content(LINE))
                    .andExpect(status().isOk());
            stock(1,1);
            if (i == 0) {
                mvc.perform(delete(url + "/parts/10").header("Authorization", MECHANIC))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.totalCost").value(0));
            } else {
                transition(url, "CANCELLED", 200);
            }
            stock(1,0);
        }
    }

    @Test
    void rollsBackReservationAndLineIfTotalOverflows() throws Exception {
        String url = create("9999999999.99");
        mvc.perform(post(url + "/parts").header("Authorization", MECHANIC).contentType("application/json").content(LINE))
                .andExpect(status().isConflict());
        stock(1,0);
        mvc.perform(get(url).header("Authorization", MECHANIC)).andExpect(jsonPath("$.parts").isEmpty());
    }

    @Test
    void rejectsAnonymousRequestsAndUnknownVehicles() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).header("Authorization", MECHANIC).contentType("application/json")
                .content("""
                        {"vehicleId":99,"description":"Repair","laborCost":0}
                        """)).andExpect(status().isNotFound());
    }
}
