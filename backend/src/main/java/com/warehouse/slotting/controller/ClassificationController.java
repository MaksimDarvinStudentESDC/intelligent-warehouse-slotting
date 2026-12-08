package com.warehouse.slotting.controller;

import com.warehouse.slotting.service.ClassificationService;
import com.warehouse.slotting.exception.UseCaseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/classifications")
public class ClassificationController {

    private final ClassificationService service;

    public ClassificationController(ClassificationService service) {
        this.service = service;
    }

    public record RunClassificationRequest(
            Long warehouseId,
            LocalDate windowStart,
            LocalDate windowEnd,
            BigDecimal abcAShare,
            BigDecimal abcBShare,
            BigDecimal forecastDays
    ) { }

    @PostMapping("/run")
    @ResponseStatus(HttpStatus.CREATED)
    public ClassificationService.ClassificationResult run(
            @RequestBody RunClassificationRequest request) {
        if (request.forecastDays() == null) {
            return service.run(request.warehouseId(), request.windowStart(), request.windowEnd(),
                    request.abcAShare(), request.abcBShare());
        }
        int forecastDays;
        try {
            forecastDays = request.forecastDays().intValueExact();
        } catch (ArithmeticException exception) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT,
                    "Forecast days must be a whole number between 1 and 90");
        }
        return service.run(request.warehouseId(), request.windowStart(), request.windowEnd(),
                request.abcAShare(), request.abcBShare(), forecastDays);
    }
}
