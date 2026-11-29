package com.warehouse.slotting.service;

public record WeightedScoreConfig(
        double distanceWeight,
        double classWeight,
        double expiryWeight,
        double utilizationWeight,
        int expiryHorizonDays
) {

    private static final double WEIGHT_SUM_TOLERANCE = 1e-9;

    public WeightedScoreConfig {
        validateWeight("distanceWeight", distanceWeight);
        validateWeight("classWeight", classWeight);
        validateWeight("expiryWeight", expiryWeight);
        validateWeight("utilizationWeight", utilizationWeight);

        double totalWeight = distanceWeight
                + classWeight
                + expiryWeight
                + utilizationWeight;

        if (Math.abs(totalWeight - 1.0) > WEIGHT_SUM_TOLERANCE) {
            throw new IllegalArgumentException(
                    "Scoring weights must sum to 1.0"
            );
        }

        if (expiryHorizonDays <= 0) {
            throw new IllegalArgumentException(
                    "Expiry horizon must be greater than zero"
            );
        }
    }

    public static WeightedScoreConfig defaults() {
        return new WeightedScoreConfig(
                0.35,
                0.25,
                0.25,
                0.15,
                30
        );
    }

    private static void validateWeight(
            String name,
            double weight
    ) {
        if (!Double.isFinite(weight)
                || weight < 0.0
                || weight > 1.0) {
            throw new IllegalArgumentException(
                    name + " must be a finite value between 0 and 1"
            );
        }
    }
}