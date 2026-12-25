package com.workshopmanager.vehicle;

import com.workshopmanager.customer.Customer;
import com.workshopmanager.customer.CustomerRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class VehicleService {

    private static final Set<String> SORT_FIELDS = Set.of("id", "createdAt", "updatedAt",
            "licensePlate", "brand", "model", "year", "mileage", "fuelType");

    private final VehicleRepository vehicles;
    private final CustomerRepository customers;
    private final JdbcClient jdbc;

    Page<VehicleResponse> list(String search, Long customerId, Pageable pageable) {
        if (pageable.getSort().stream().anyMatch(order -> !SORT_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported sort field");
        }
        return vehicles.search(search, customerId, pageable).map(VehicleResponse::from);
    }

    VehicleResponse get(Long id) {
        return VehicleResponse.from(find(id));
    }

    @Transactional
    VehicleResponse create(VehicleRequest request) {
        var vehicle = new Vehicle(owner(request.customerId()), request.licensePlate(),
                request.brand(), request.model(), request.year(), request.mileage(), request.fuelType());
        return VehicleResponse.from(vehicles.saveAndFlush(vehicle));
    }

    @Transactional
    VehicleResponse update(Long id, VehicleRequest request) {
        var vehicle = find(id);
        vehicle.update(owner(request.customerId()), request.licensePlate(),
                request.brand(), request.model(), request.year(), request.mileage(), request.fuelType());
        vehicles.flush();
        return VehicleResponse.from(vehicle);
    }

    @Transactional
    void delete(Long id) {
        int deleted = jdbc.sql("delete from vehicles where id = ? and not has_orders").param(id).update();
        if (deleted == 0) {
            find(id);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle has work orders");
        }
    }

    private Vehicle find(Long id) {
        return vehicles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
    }

    private Customer owner(Long id) {
        return customers.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
    }
}
