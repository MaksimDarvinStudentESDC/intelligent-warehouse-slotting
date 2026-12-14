package com.warehouse.slotting.controller;

import com.warehouse.slotting.dto.RecommendationResponse;
import com.warehouse.slotting.service.RecommendationService;
import org.springframework.web.bind.annotation.*;
import com.warehouse.slotting.exception.UseCaseException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {
    private static final Logger LOG = LoggerFactory.getLogger(RecommendationController.class);

    private final RecommendationService service;
    public RecommendationController(RecommendationService service) { this.service = service; }

    @GetMapping("/batches/{batchId}")
    public RecommendationResponse recommend(@PathVariable Long batchId,
            @RequestParam(required = false) Integer topN,
            @RequestParam(defaultValue = "nearest_feasible") String strategy,
            @RequestParam(required = false) Integer forecastDays) {
        String requestId = UUID.randomUUID().toString();
        long started = System.nanoTime();
        RecommendationResponse response;
        try {
            response = forecastDays == null
                    ? service.recommend(batchId, topN, strategy)
                    : service.recommendWithForecast(batchId, topN, strategy, forecastDays);
        } catch (RuntimeException ex) {
            var log = ex instanceof UseCaseException ? LOG.atWarn() : LOG.atError();
            log.addKeyValue("event", "recommendation.calculation")
                    .addKeyValue("outcome", ex instanceof UseCaseException ? "rejected" : "failed")
                    .addKeyValue("request_id", requestId)
                    .addKeyValue("batch_id", batchId)
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                    .addKeyValue("error_type", ex instanceof UseCaseException error
                            ? error.kind().name() : ex.getClass().getSimpleName())
                    .log("Recommendation calculation unsuccessful");
            throw ex;
        }
        LOG.atInfo().addKeyValue("event", "recommendation.calculation")
                .addKeyValue("outcome", "succeeded")
                .addKeyValue("request_id", requestId)
                .addKeyValue("batch_id", batchId)
                .addKeyValue("strategy", response.strategy())
                .addKeyValue("feasible_count", response.feasibleCount())
                .addKeyValue("recommendation_count", response.recommendations().size())
                .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                .log("Recommendation calculation completed");
        return response;
    }
}
