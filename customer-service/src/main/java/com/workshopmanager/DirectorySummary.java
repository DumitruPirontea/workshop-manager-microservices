package com.workshopmanager;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class DirectorySummary {
    private final JdbcClient jdbc;

    record Summary(long customers, long vehicles) {}

    @GetMapping("/internal/summary")
    Summary summary() {
        return jdbc.sql("select (select count(*) from customers), (select count(*) from vehicles)")
                .query((rs, row) -> new Summary(rs.getLong(1), rs.getLong(2))).single();
    }
}
