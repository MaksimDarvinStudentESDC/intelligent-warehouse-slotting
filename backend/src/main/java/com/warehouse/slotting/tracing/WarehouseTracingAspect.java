package com.warehouse.slotting.tracing;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@ConditionalOnProperty(name = "management.tracing.enabled", havingValue = "true")
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class WarehouseTracingAspect {
    private final WarehouseTracing tracing;

    public WarehouseTracingAspect(WarehouseTracing tracing) {
        this.tracing = tracing;
    }

    // Outside transactions and cache advice, so both a hit and a miss get an enclosing span.
    @Around(value = "@annotation(operation)", argNames = "joinPoint,operation")
    public Object observedOperation(ProceedingJoinPoint joinPoint, WarehouseSpan operation) throws Throwable {
        return tracing.observe(operation.value(), joinPoint::proceed);
    }

    @Around("execution(* com.warehouse.slotting.repository.LocationRepository.findPhysicallyFeasibleCandidates(..))")
    public Object candidateRead(ProceedingJoinPoint joinPoint) throws Throwable {
        return tracing.observe("warehouse.db.candidates", joinPoint::proceed);
    }
}
