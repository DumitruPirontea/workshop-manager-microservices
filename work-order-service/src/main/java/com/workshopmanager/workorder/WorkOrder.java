package com.workshopmanager.workorder;

import com.workshopmanager.common.TimestampedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "work_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkOrder extends TimestampedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vehicle_id", nullable = false, updatable = false)
    private Long vehicleId;

    private long stockRevision;

    long nextStockRevision() {
        return ++stockRevision;
    }

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkOrderStatus status = WorkOrderStatus.PENDING;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal laborCost = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal totalCost = BigDecimal.ZERO;

    @Column(name = "completed_at")
    private Instant completedAt;

    public WorkOrder(Long vehicleId, String description) {
        this.vehicleId = vehicleId;
        this.description = description;
    }

    void edit(String description, BigDecimal laborCost) {
        this.description = description;
        this.laborCost = laborCost;
    }

    void recalculate(BigDecimal partsCost) {
        totalCost = laborCost.add(partsCost);
    }

    void changeStatus(WorkOrderStatus next) {
        status = next;
        if (next == WorkOrderStatus.COMPLETED) {
            completedAt = Instant.now();
        }
    }
}
