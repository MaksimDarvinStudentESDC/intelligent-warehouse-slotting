package com.warehouse.slotting.experiment.model;

import com.warehouse.slotting.entity.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public record WarehouseSnapshot(ScenarioDefinition definition, Map<Long, Product> products,
                                Map<Long, Location> locations, List<Batch> initialStock,
                                Map<Long, Long> initialPlacements, List<Batch> arrivals,
                                List<DemandEvent> demandHistory, List<DemandEvent> futureDemand,
                                Set<Conflict> conflicts) {
    public WarehouseSnapshot {
        Objects.requireNonNull(definition);
        products = Collections.unmodifiableMap(new TreeMap<>(products));
        locations = Collections.unmodifiableMap(new TreeMap<>(locations));
        initialStock = List.copyOf(initialStock);
        initialPlacements = Collections.unmodifiableMap(new TreeMap<>(initialPlacements));
        arrivals = List.copyOf(arrivals);
        demandHistory = List.copyOf(demandHistory);
        futureDemand = List.copyOf(futureDemand);
        var sorted = new TreeSet<Conflict>(Comparator.comparing(Conflict::firstGroup).thenComparing(Conflict::secondGroup));
        sorted.addAll(conflicts);
        conflicts = Collections.unmodifiableSet(sorted);
    }

    public record Product(long id, String sku, String name, int lengthMm, int widthMm, int heightMm,
                          BigDecimal unitWeightKg, String compatibilityGroup, Integer shelfLifeDays,
                          OutboundFlow outboundFlow) {
        public Product {
            Objects.requireNonNull(sku);
            Objects.requireNonNull(name);
            Objects.requireNonNull(outboundFlow);
            if (id <= 0 || lengthMm <= 0 || widthMm <= 0 || heightMm <= 0 || unitWeightKg.signum() <= 0)
                throw new IllegalArgumentException("Invalid product");
        }

        public BigDecimal unitVolumeDm3() {
            return BigDecimal.valueOf((long) lengthMm * widthMm * heightMm, 6);
        }
    }

    public record Location(long id, String code, long zoneId, ZoneType zoneType, BigDecimal volumeCapacityDm3,
                           BigDecimal maxWeightKg, int maxLengthMm, int maxWidthMm, int maxHeightMm,
                           BigDecimal distanceToReceivingM, BigDecimal distanceToPickingM,
                           BigDecimal distanceToShippingM, AccessTier tierToPicking, AccessTier tierToShipping,
                           boolean active) {
        public BigDecimal distanceToDestination(OutboundFlow flow) {
            return flow == OutboundFlow.PICKING ? distanceToPickingM : distanceToShippingM;
        }

        public AccessTier tierFor(OutboundFlow flow) {
            return flow == OutboundFlow.PICKING ? tierToPicking : tierToShipping;
        }
    }

    public record Batch(long id, String code, long productId, int quantity, BigDecimal volumeDm3, BigDecimal weightKg,
                        LocalDate receivingDate, LocalDate expiryDate, int arrivalSeq) {
        public Batch {
            Objects.requireNonNull(code);
            Objects.requireNonNull(receivingDate);
            if (id <= 0 || productId <= 0 || quantity <= 0 || volumeDm3.signum() <= 0 || weightKg.signum() <= 0)
                throw new IllegalArgumentException("Invalid batch");
        }
    }

    public record DemandEvent(long productId, LocalDate date, int quantity) {
        public DemandEvent {
            Objects.requireNonNull(date);
            if (productId <= 0 || quantity < 0) throw new IllegalArgumentException("Invalid demand");
        }
    }

    public record Conflict(String firstGroup, String secondGroup) {
        public Conflict {
            Objects.requireNonNull(firstGroup);
            Objects.requireNonNull(secondGroup);
            if (firstGroup.compareTo(secondGroup) > 0) {
                String t = firstGroup;
                firstGroup = secondGroup;
                secondGroup = t;
            }
        }
    }
}
