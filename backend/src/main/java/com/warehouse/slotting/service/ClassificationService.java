package com.warehouse.slotting.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.entity.Product;
import com.warehouse.slotting.entity.Warehouse;
import com.warehouse.slotting.entity.WarehouseKind;
import com.warehouse.slotting.repository.ClassificationRepository;
import com.warehouse.slotting.repository.ProductRepository;
import com.warehouse.slotting.repository.WarehouseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ClassificationService {
    private final ClassificationRepository classification;
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final ClassificationCalculator calculator = new ClassificationCalculator();

    public ClassificationService(ClassificationRepository classification, ProductRepository products,
                                 WarehouseRepository warehouses) {
        this.classification = classification;
        this.products = products;
        this.warehouses = warehouses;
    }

    public record ProductClassification(Long productId, String sku, String abcClass,
                                        String xyzClass, long movementCount,
                                        BigDecimal cumulativeShare, BigDecimal cv, String note,
                                        DemandForecast forecast) {
        @JsonProperty("xyzNote")
        public String xyzNote() {
            return xyzClass == null ? "insufficient data" : null;
        }
    }

    public record ClassificationResult(Long runId, Long warehouseId, LocalDate windowStart,
                                       LocalDate windowEnd, List<ProductClassification> products,
                                       double abcAShare, double abcBShare, Integer forecastDays) { }

    /** Creates one persisted classification run for a LIVE warehouse. */
    @Transactional
    public ClassificationResult run(Long warehouseId, LocalDate start, LocalDate end) {
        return run(warehouseId, start, end, null, null);
    }

    @Transactional
    public ClassificationResult run(Long warehouseId, LocalDate start, LocalDate end,
                                    BigDecimal abcAShare, BigDecimal abcBShare) {
        return run(warehouseId, start, end, abcAShare, abcBShare, null);
    }

    @Transactional
    public ClassificationResult run(Long warehouseId, LocalDate start, LocalDate end,
                                    BigDecimal abcAShare, BigDecimal abcBShare, Integer forecastDays) {
        if (forecastDays != null && (forecastDays < 1 || forecastDays > DemandForecast.MAX_HORIZON_DAYS)) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Forecast days must be between 1 and 90");
        }
        validateAbcShares(abcAShare, abcBShare);
        double aShare = abcAShare == null ? ClassificationCalculator.DEFAULT_A_SHARE : abcAShare.doubleValue();
        double bShare = abcBShare == null ? ClassificationCalculator.DEFAULT_B_SHARE : abcBShare.doubleValue();
        if (warehouseId == null || start == null || end == null || start.isAfter(end)) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Invalid warehouse or date range");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(start, end) > 3650) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Window must not exceed 3651 days");
        }
        Warehouse warehouse = warehouses.findById(warehouseId)
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Warehouse not found"));
        if (warehouse.getKind() != WarehouseKind.LIVE) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT,
                    "Persisted classification runs are supported only for LIVE warehouses");
        }

        List<Product> warehouseProducts = new ArrayList<>(
                products.findByWarehouseIdAndArchivedFalse(warehouseId));
        Map<Long, Map<LocalDate, Integer>> quantities = new HashMap<>();
        Map<Long, Long> picks = new HashMap<>();
        classification.forEachOutboundMovement(warehouseId, start, end, movement -> {
            quantities.computeIfAbsent(movement.productId(), ignored -> new HashMap<>())
                    .merge(movement.day(), movement.quantity(), Integer::sum);
            picks.merge(movement.productId(), (long) movement.picksCount(), Long::sum);
        });

        warehouseProducts.sort(Comparator
                .comparingLong((Product p) -> picks.getOrDefault(p.getId(), 0L)).reversed()
                .thenComparing(Product::getId));
        long totalPicks = warehouseProducts.stream()
                .mapToLong(p -> picks.getOrDefault(p.getId(), 0L)).sum();

        Long runId = classification.createRun(warehouseId, start, end, aShare, bShare,
                ClassificationCalculator.X_MAX, ClassificationCalculator.Y_MAX);

        List<ProductClassification> results = new ArrayList<>();
        long cumulativePicks = 0;
        for (Product product : warehouseProducts) {
            long productPicks = picks.getOrDefault(product.getId(), 0L);
            ClassificationCalculator.AbcClass abc = productPicks == 0 ? ClassificationCalculator.AbcClass.C
                    : calculator.calculateAbc(cumulativePicks, totalPicks, aShare, bShare);
            cumulativePicks += productPicks;

            List<Integer> daily = new ArrayList<>();
            Map<LocalDate, Integer> byDay = quantities.getOrDefault(product.getId(), Map.of());
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                daily.add(byDay.getOrDefault(date, 0));
            }
            Double cvValue = calculator.calculateClassificationCv(daily);
            ClassificationCalculator.XyzClass xyz = calculator.calculateXyz(cvValue,
                    ClassificationCalculator.X_MAX, ClassificationCalculator.Y_MAX);
            BigDecimal cumulativeShare = totalPicks == 0 ? null
                    : BigDecimal.valueOf((double) cumulativePicks / totalPicks)
                    .setScale(5, RoundingMode.HALF_UP);
            BigDecimal cv = cvValue == null ? null
                    : BigDecimal.valueOf(cvValue).setScale(4, RoundingMode.HALF_UP);
            String note = productPicks == 0 ? "no data" : xyz == null ? "insufficient data" : null;

            classification.saveProductClasses(runId, warehouseId, product.getId(), abc.name(),
                    xyz == null ? null : xyz.name(), Math.toIntExact(productPicks),
                    cumulativeShare, cv, note);
            DemandForecast forecast = forecastDays == null ? null : DemandForecast.estimate(daily);
            results.add(new ProductClassification(product.getId(), product.getSku(),
                    abc.name(), xyz == null ? null : xyz.name(), productPicks,
                    cumulativeShare, cv, note, forecast));
        }
        return new ClassificationResult(runId, warehouseId, start, end, List.copyOf(results), aShare, bShare, forecastDays);
    }
    private static void validateAbcShares(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return;
        if (a == null || b == null || a.signum() <= 0 || b.signum() <= 0
                || a.stripTrailingZeros().scale() > 3 || b.stripTrailingZeros().scale() > 3
                || a.add(b).compareTo(BigDecimal.ONE) >= 0) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT,
                    "Provide both ABC shares as positive fractions with at most 3 decimal places and a sum below 1");
        }
    }
}
