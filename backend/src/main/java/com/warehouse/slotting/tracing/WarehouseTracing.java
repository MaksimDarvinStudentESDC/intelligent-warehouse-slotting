package com.warehouse.slotting.tracing;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.trace.StatusCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/** Explicit business spans and context hand-off to the existing bounded import executor. */
@Component
public class WarehouseTracing {
    private final Supplier<Tracer> tracer;

    @Autowired
    public WarehouseTracing(ObjectProvider<Tracer> provider) {
        this(provider::getIfAvailable);
    }

    private WarehouseTracing(Supplier<Tracer> tracer) {
        this.tracer = tracer;
    }

    /** For isolated service tests and other non-Spring callers. */
    public static WarehouseTracing disabled() {
        return new WarehouseTracing(() -> null);
    }

    @FunctionalInterface
    public interface Operation {
        Object run() throws Throwable;
    }

    public Object observe(String name, Operation operation) throws Throwable {
        Tracer current = tracer.get();
        if (current == null) return operation.run();
        return within(current, current.nextSpan().name(name).start(), operation);
    }

    private Object within(Tracer current, Span span, Operation operation) throws Throwable {
        try (Tracer.SpanInScope scope = current.withSpan(span)) {
            try {
                return operation.run();
            } catch (Throwable failure) {
                markFailure(failure);
                throw failure;
            }
        } finally {
            span.end();
        }
    }

    /**
     * Capture the submitting span now, not on the worker thread. The child starts only
     * when execution starts (queue waiting time is not included). The scope is closed
     * even if the task fails; no trace MDC may leak to the next task.
     */
    public Runnable background(String name, Runnable work) {
        Tracer current = tracer.get();
        if (current == null) return work;
        Span parent = current.currentSpan();
        return () -> {
            Span span = (parent == null ? current.nextSpan() : current.nextSpan(parent)).name(name).start();
            try {
                within(current, span, () -> {
                    work.run();
                    return null;
                });
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable impossible) {
                throw new IllegalStateException("Unexpected checked exception in import worker", impossible);
            }
        };
    }

    /**
     * Mark failed business operations without exporting exception messages, stack traces,
     * request arguments, SQL, tokens, file names or CSV values.
     */
    public void markFailure(Throwable failure) {
        Tracer current = tracer.get();
        if (current != null && current.currentSpan() != null) {
            current.currentSpan().tag("error.type", failure.getClass().getName());
            io.opentelemetry.api.trace.Span.current().setStatus(StatusCode.ERROR);
        }
    }
}
