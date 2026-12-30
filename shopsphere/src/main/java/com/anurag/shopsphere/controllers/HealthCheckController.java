package com.anurag.shopsphere.controllers;

import com.anurag.shopsphere.utils.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

@RestController
@RequestMapping("/api/v1/health-check")
@Slf4j
public class HealthCheckController {

    private static final int DB_VALIDATION_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;

    public HealthCheckController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<HealthStatus>> healthCheck() {
        boolean databaseUp = isDatabaseUp();

        if (databaseUp) {
            return ResponseEntity.ok(
                    ApiResponse.ok("ShopSphere application is running", new HealthStatus("UP", "UP"))
            );
        }

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.ok("ShopSphere application is degraded", new HealthStatus("DOWN", "DOWN")));
    }

    private boolean isDatabaseUp() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(DB_VALIDATION_TIMEOUT_SECONDS);
        } catch (SQLException ex) {
            log.warn("Health check database connectivity failed: {}", ex.getMessage());
            return false;
        }
    }

    public record HealthStatus(String status, String database) {
    }
}
