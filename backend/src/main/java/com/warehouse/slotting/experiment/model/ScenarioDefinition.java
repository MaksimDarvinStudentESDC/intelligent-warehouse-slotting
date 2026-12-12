package com.warehouse.slotting.experiment.model;

import java.time.LocalDate;
import java.util.Objects;

public record ScenarioDefinition(Type type, Scale scale, Purpose purpose, long seed, LocalDate startDate) {
    public static final int DEMAND_HISTORY_DAYS = 90, SIMULATION_DAYS = 7;

    public ScenarioDefinition {
        Objects.requireNonNull(type);
        Objects.requireNonNull(scale);
        Objects.requireNonNull(purpose);
        Objects.requireNonNull(startDate);
        if (purpose == Purpose.TUNING && (seed < 1 + type.ordinal() * 5 || seed > 5 + type.ordinal() * 5) || purpose == Purpose.VALIDATION && (seed < 101 + type.ordinal() * 10 || seed > 110 + type.ordinal() * 10))
            throw new IllegalArgumentException("Invalid seed for purpose");
    }

    public String code() {
        return "%s-%s-%s-%03d".formatted(purpose, type, scale, seed);
    }

    public LocalDate endDate() {
        return startDate.plusDays(6);
    }

    public enum Type {
        S1(.20, .50, .10), S2(.50, .45, .10), S3(.20, .50, .40);
        public final double initialUtilization, incomingVolumeRatio, shortShelfLifeRatio;

        Type(double a, double b, double c) {
            initialUtilization = a;
            incomingVolumeRatio = b;
            shortShelfLifeRatio = c;
        }
    }

    public enum Scale {
        MICRO(5, 5, 10), SMALL(50, 100, 200), MEDIUM(200, 500, 1000), LARGE(1000, 5000, 10000);
        public final int locationCount, productCount, arrivalCount;

        Scale(int a, int b, int c) {
            locationCount = a;
            productCount = b;
            arrivalCount = c;
        }
    }

    public enum Purpose {TEST, TUNING, VALIDATION}
}
