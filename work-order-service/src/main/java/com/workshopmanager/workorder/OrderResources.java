package com.workshopmanager.workorder;

import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/** Narrow access to the shared schema for the duration of the order transaction. */
@Repository
@RequiredArgsConstructor
class OrderResources {
    private final JdbcClient jdbc;

    void requireVehicle(Long id) {
        if (!jdbc.sql("select exists(select 1 from vehicles where id = ?)")
                .param(id).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found");
        }
    }

    BigDecimal reserve(Long partId, int quantity) {
        var price = jdbc.sql("""
                update parts set reserved_quantity = reserved_quantity + :quantity, updated_at = now()
                where id = :id and :quantity > 0 and stock_quantity - reserved_quantity >= :quantity
                returning unit_price
                """).param("id", partId).param("quantity", quantity).query(BigDecimal.class).optional();
        if (price.isPresent()) return price.get();
        if (!jdbc.sql("select exists(select 1 from parts where id = ?)")
                .param(partId).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Part not found");
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient available stock");
    }

    void settle(Long partId, int quantity, boolean consume) {
        int changed = jdbc.sql("""
                update parts set reserved_quantity = reserved_quantity - :quantity,
                                 stock_quantity = stock_quantity - :used, updated_at = now()
                where id = :id and :quantity > 0 and reserved_quantity >= :quantity
                """).param("id", partId).param("quantity", quantity)
                .param("used", consume ? quantity : 0).update();
        if (changed != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reservation mismatch");
        }
    }
}
