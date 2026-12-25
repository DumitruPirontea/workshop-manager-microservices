package com.workshopmanager.vehicle;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
class VehicleHistory {
    private final JdbcClient jdbc;

    // Orders are never deleted. This marker and vehicle deletion compete for the same row.
    @PutMapping("/internal/vehicles/{id}/history")
    void keepVehicle(@PathVariable Long id) {
        if (jdbc.sql("update vehicles set has_orders = true where id = ?").param(id).update() == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found");
        }
    }
}
