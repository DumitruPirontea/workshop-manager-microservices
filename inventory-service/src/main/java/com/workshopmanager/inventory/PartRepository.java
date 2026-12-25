package com.workshopmanager.inventory;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PartRepository extends JpaRepository<Part, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Part e where e.id = :id")
    Optional<Part> lockById(Long id);

    @Query("""
            select p from Part p
            where (:lowStock = false or p.stockQuantity - p.reservedQuantity <= p.minimumStock)
              and (lower(p.name) like lower(concat('%', :search, '%'))
                or lower(p.reference) like lower(concat('%', :search, '%')))
            """)
    Page<Part> search(String search, boolean lowStock, Pageable pageable);
}
