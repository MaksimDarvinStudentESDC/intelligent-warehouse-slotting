package com.warehouse.slotting.experiment.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import com.warehouse.slotting.experiment.dto.ExperimentDto.*;
import com.warehouse.slotting.experiment.service.ExperimentService;

@RestController
@RequestMapping("/api/experiments")
public class ExperimentController {
    private final ExperimentService service;

    public ExperimentController(ExperimentService s) {
        service = s;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Created create(@RequestBody Request request) {
        return new Created(service.create(request));
    }

    @GetMapping
    public Object list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public Object status(@PathVariable long id) {
        return service.status(id);
    }

    @GetMapping("/{id}/results")
    public Object results(@PathVariable long id) {
        return service.results(id);
    }

    @GetMapping("/{id}/comparison")
    public Object comparison(@PathVariable long id) {
        return service.comparison(id);
    }
}