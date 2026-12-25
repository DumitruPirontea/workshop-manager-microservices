package com.workshopmanager.workorder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "work_order_parts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkOrderPart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_order_id", nullable = false)
    private WorkOrder workOrder;

    @Column(name = "part_id", nullable = false, updatable = false)
    private Long partId;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    public WorkOrderPart(WorkOrder workOrder, Long partId, int quantity, BigDecimal unitPrice) {
        this.workOrder = workOrder;
        this.partId = partId;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }
}
