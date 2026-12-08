package com.warehouse.slotting.controller;

import com.warehouse.slotting.service.ConstraintViolationService;
import com.warehouse.slotting.service.ConstraintViolationService.Category;
import com.warehouse.slotting.service.ConstraintViolationService.Report;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/warehouses/{warehouseId}/violations")
public class ConstraintViolationController {
    private final ConstraintViolationService violations;

    public ConstraintViolationController(ConstraintViolationService violations) {
        this.violations = violations;
    }

    @GetMapping
    public Report report(@PathVariable long warehouseId,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime until,
                         @RequestParam(required = false) Category category,
                         @RequestParam(defaultValue = "0") int page) {
        return violations.report(warehouseId, from, until, category, page);
    }
}
