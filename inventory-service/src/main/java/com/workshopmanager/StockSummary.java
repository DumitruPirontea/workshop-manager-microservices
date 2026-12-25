package com.workshopmanager;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class StockSummary {
    private final JdbcClient jdbc;

    record Summary(long lowStockParts) {}

    @GetMapping("/internal/summary")
    Summary summary() {
        return jdbc.sql("select count(*) from parts where stock_quantity - reserved_quantity <= minimum_stock")
                .query((rs, row) -> new Summary(rs.getLong(1))).single();
    }
}
