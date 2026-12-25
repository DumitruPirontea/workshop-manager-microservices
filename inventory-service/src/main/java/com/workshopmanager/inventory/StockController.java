package com.workshopmanager.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
class StockController {
    private final JdbcClient jdbc;

    enum Action { RESERVE, REMOVE, COMPLETED, CANCELLED }
    record Movement(@NotNull Action action, Long partId, int quantity, BigDecimal budget) {}
    record Receipt(long revision, String action, Long partId, int quantity, BigDecimal price) {}
    record Held(long partId, int quantity) {}

    // One writer per order. A lost HTTP response can be replayed after the local commit.
    @PutMapping("/internal/stock/{orderId}/{revision}")
    @Transactional
    BigDecimal apply(@PathVariable @Positive long orderId, @PathVariable @Positive long revision,
                     @RequestBody @Valid Movement command) {
        jdbc.sql("""
                insert into stock_receipts values (?, 0, 'NEW', null, 0, 0)
                on conflict do nothing
                """).param(orderId).update();
        var last = jdbc.sql("""
                select revision, action, part_id, quantity, price from stock_receipts
                where order_id = ? for update
                """).param(orderId).query(Receipt.class).single();
        if (revision == last.revision() && last.action().equals(command.action().name())
                && Objects.equals(last.partId(), command.partId()) && last.quantity() == command.quantity()) {
            return last.price();
        }
        if (revision != last.revision() + 1 || last.action().equals("COMPLETED") || last.action().equals("CANCELLED")) {
            throw conflict("Stock revision mismatch");
        }
        var price = switch (command.action()) {
            case RESERVE -> reserve(orderId, command);
            case REMOVE, COMPLETED, CANCELLED -> settle(orderId, command);
        };
        jdbc.sql("""
                update stock_receipts set revision=?, action=?, part_id=?, quantity=?, price=? where order_id=?
                """).params(revision, command.action().name(), command.partId(), command.quantity(), price, orderId).update();
        return price;
    }

    private BigDecimal reserve(long orderId, Movement command) {
        if (command.quantity() <= 0 || command.budget() == null || command.partId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var price = jdbc.sql("""
                update parts set reserved_quantity = reserved_quantity + :qty, updated_at = now()
                where id = :id and stock_quantity - reserved_quantity >= :qty returning unit_price
                """).param("qty", command.quantity()).param("id", command.partId()).query(BigDecimal.class).optional();
        if (price.isEmpty()) {
            if (!jdbc.sql("select exists(select 1 from parts where id=?)").param(command.partId()).query(Boolean.class).single()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Part not found");
            }
            throw conflict("Insufficient stock");
        }
        if (price.get().multiply(BigDecimal.valueOf(command.quantity())).compareTo(command.budget()) > 0) {
            throw conflict("Order total exceeds limit");
        }
        jdbc.sql("insert into reservations values (?, ?, ?, 'HELD')")
                .params(orderId, command.partId(), command.quantity()).update();
        return price.get();
    }

    private BigDecimal settle(long orderId, Movement command) {
        boolean remove = command.action() == Action.REMOVE;
        var held = jdbc.sql("""
                select part_id, quantity from reservations
                where order_id=? and state='HELD' order by part_id
                """).param(orderId).query(Held.class).list();
        if (remove) {
            held = held.stream().filter(h -> Objects.equals(h.partId(), command.partId())).toList();
            if (held.isEmpty()) throw conflict("Part not reserved");
        }
        for (var line : held) {
            int used = command.action() == Action.COMPLETED ? line.quantity() : 0;
            jdbc.sql("""
                    update parts set reserved_quantity=reserved_quantity-?,
                    stock_quantity=stock_quantity-?, updated_at=now() where id=?
                    """).params(line.quantity(), used, line.partId()).update();
        }
        if (remove) {
            jdbc.sql("delete from reservations where order_id=? and part_id=?").params(orderId, command.partId()).update();
        } else {
            jdbc.sql("update reservations set state=? where order_id=?").params(command.action().name(), orderId).update();
        }
        return BigDecimal.ZERO;
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
