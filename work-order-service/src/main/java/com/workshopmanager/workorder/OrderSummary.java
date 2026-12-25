package com.workshopmanager.workorder;

import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class OrderSummary {
    private final JdbcClient jdbc;
    private final WorkOrderRepository orders;

    record Summary(long pendingOrders, long inProgressOrders, long completedOrders,
                   BigDecimal revenue, List<WorkOrderResponse> latestOrders) {}

    @GetMapping("/internal/summary")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Summary summary() {
        var latest = orders.findAll(PageRequest.of(0, 5, Sort.by("id").descending()))
                .map(WorkOrderResponse::from).getContent();
        return jdbc.sql("""
                select count(*) filter (where status='PENDING'),
                       count(*) filter (where status='IN_PROGRESS'),
                       count(*) filter (where status='COMPLETED'),
                       coalesce(sum(total_cost) filter (where status='COMPLETED'),0)
                from work_orders
                """).query((rs, row) -> new Summary(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        rs.getBigDecimal(4), latest)).single();
    }
}
