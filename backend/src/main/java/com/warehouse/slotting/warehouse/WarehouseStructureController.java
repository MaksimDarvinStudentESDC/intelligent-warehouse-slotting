package com.warehouse.slotting.warehouse;

import com.warehouse.slotting.entity.AccessTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/warehouses/{warehouseId}/structure")
public class WarehouseStructureController {
    private final WarehouseStructureService structure;

    public WarehouseStructureController(WarehouseStructureService structure) {
        this.structure = structure;
    }

    public record ZoneInput(@NotBlank @Size(max = 32) String code,
                            @NotBlank @Size(max = 128) String name,
                            @NotNull AccessTier tierToPicking, @NotNull AccessTier tierToShipping) {}

    public record LocationInput(@NotBlank @Size(max = 32) String code, @NotNull @Positive Long zoneId,
                                @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal capacityDm3,
                                @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal maxWeightKg,
                                @NotNull @Positive Integer maxLengthMm, @NotNull @Positive Integer maxWidthMm,
                                @NotNull @Positive Integer maxHeightMm,
                                @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal distanceToReceivingM,
                                @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal distanceToPickingM,
                                @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal distanceToShippingM,
                                @NotNull Boolean active, @PositiveOrZero Long version) {}

    public record ZoneView(long id, String code, String name, AccessTier tierToPicking, AccessTier tierToShipping) {}
    public record LocationView(long id, long version, String code, long zoneId, BigDecimal capacityDm3,
                               BigDecimal maxWeightKg, int maxLengthMm, int maxWidthMm, int maxHeightMm,
                               BigDecimal distanceToReceivingM, BigDecimal distanceToPickingM,
                               BigDecimal distanceToShippingM, boolean active) {}
    public record Structure(List<ZoneView> zones, List<LocationView> locations) {}

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidInput(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .distinct().sorted().collect(java.util.stream.Collectors.joining("; "));
        return Map.of("message", message);
    }

    @GetMapping
    public Structure list(@PathVariable long warehouseId) {
        return structure.list(warehouseId);
    }

    @PostMapping("/zones")
    @ResponseStatus(HttpStatus.CREATED)
    public ZoneView createZone(@PathVariable long warehouseId, @Valid @RequestBody ZoneInput input) {
        return structure.saveZone(warehouseId, null, input);
    }

    @PutMapping("/zones/{id}")
    public ZoneView updateZone(@PathVariable long warehouseId, @PathVariable long id,
                               @Valid @RequestBody ZoneInput input) {
        return structure.saveZone(warehouseId, id, input);
    }

    @PostMapping("/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public LocationView createLocation(@PathVariable long warehouseId, @Valid @RequestBody LocationInput input) {
        return structure.saveLocation(warehouseId, null, input);
    }

    @PutMapping("/locations/{id}")
    public LocationView updateLocation(@PathVariable long warehouseId, @PathVariable long id,
                                       @Valid @RequestBody LocationInput input) {
        return structure.saveLocation(warehouseId, id, input);
    }
}
