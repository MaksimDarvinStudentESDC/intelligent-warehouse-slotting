package com.warehouse.slotting.controller;
import com.warehouse.slotting.dto.*;
import com.warehouse.slotting.service.PlacementService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.warehouse.slotting.exception.UseCaseException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@RestController
@RequestMapping("/api/placements")
public class PlacementController {
    private static final Logger LOG = LoggerFactory.getLogger(PlacementController.class);

    private final PlacementService service;
    public PlacementController(PlacementService service) { this.service = service; }
    @PostMapping("/confirm")
    public ResponseEntity<PlacementResponse> confirm(@Valid @RequestBody PlacementRequest request, @AuthenticationPrincipal Jwt jwt) {
        String requestId = UUID.randomUUID().toString();
        long started = System.nanoTime();
        PlacementResponse response;
        try {
            response = service.confirm(request, Long.valueOf(jwt.getSubject()));
        } catch (RuntimeException ex) {
            var log = ex instanceof UseCaseException ? LOG.atWarn() : LOG.atError();
            log.addKeyValue("event", "placement.confirmation")
                    .addKeyValue("outcome", ex instanceof UseCaseException ? "rejected" : "failed")
                    .addKeyValue("request_id", requestId)
                    .addKeyValue("batch_id", request.batchId())
                    .addKeyValue("location_id", request.locationId())
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                    .addKeyValue("error_type", ex instanceof UseCaseException error
                            ? error.kind().name() : ex.getClass().getSimpleName())
                    .log("Placement confirmation unsuccessful");
            throw ex;
        }

        // The transactional service has returned, so a failed commit cannot be logged as success.
        LOG.atInfo().addKeyValue("event", "placement.confirmation")
                .addKeyValue("outcome", "succeeded")
                .addKeyValue("request_id", requestId)
                .addKeyValue("batch_id", response.batchId())
                .addKeyValue("location_id", response.locationId())
                .addKeyValue("movement_id", response.movementId())
                .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                .log("Placement confirmed");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
