package com.warehouse.slotting.experiment.generator;

import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot.Conflict;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot.DemandEvent;

import java.math.*;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public final class SyntheticDataGenerator {
    private static final String[] GROUPS = {"GENERAL", "FOOD", "CHEMICAL", "COSMETICS", "ELECTRONICS"};
    private static final Set<Conflict> CONFLICTS = Set.of(new Conflict("CHEMICAL", "FOOD"), new Conflict("CHEMICAL", "COSMETICS"));

    public WarehouseSnapshot generate(ScenarioDefinition d) {
        Random r = new Random(d.seed());
        Map<Long, WarehouseSnapshot.Product> products = new TreeMap<>();
        Map<Long, WarehouseSnapshot.Location> locations = new TreeMap<>();
        int n = d.scale().locationCount;
        int[][] coords = new int[n][2];
        for (int i = 0; i < n; i++) {
            coords[i][0] = between(r, 5, 45);
            coords[i][1] = between(r, 5, 45);
        }
        AccessTier[] picking = tiers(coords, 50, 0), shipping = tiers(coords, 0, 50);
        for (int i = 0; i < n; i++) {
            long id = i + 1L;
            int l = between(r, 1000, 1600), w = between(r, 800, 1200), h = between(r, 800, 1800);
            int cap = between(r, 500, Math.min(2000, (int) ((long) l * w * h / 1000000)));
            locations.put(id, new WarehouseSnapshot.Location(id, code("SIM-LOC", id), 1 + picking[i].ordinal() * 3 + shipping[i].ordinal(), ZoneType.STORAGE, bd(cap), bd(between(r, 200, 1000)), l, w, h, bd(distance(coords[i], 0, 0)), bd(distance(coords[i], 50, 0)), bd(distance(coords[i], 0, 50)), picking[i], shipping[i], true));
        }
        for (long id = 1; id <= d.scale().productCount; id++) {
            // Multiples of 10 mm keep batch volume exact at database scale 3.
            int l = between(r, 5, 60) * 10, w = between(r, 5, 40) * 10, h = between(r, 5, 40) * 10;
            products.put(id, new WarehouseSnapshot.Product(id, code("SIM-SKU", id), "Synthetic product " + id, l, w, h, BigDecimal.valueOf(Math.max(1, Math.min(200, Math.round((long) l * w * h / 1_000_000.0 * (.08 + r.nextDouble() * .22) * 10))), 1), GROUPS[r.nextInt(GROUPS.length)], null, r.nextBoolean() ? OutboundFlow.PICKING : OutboundFlow.SHIPPING));
        }
        List<WarehouseSnapshot.Product> catalog = new ArrayList<>(products.values());
        List<WarehouseSnapshot.Batch> initial = new ArrayList<>(), arrivals = new ArrayList<>();
        Map<Long, Long> placements = new TreeMap<>();
        double capacity = locations.values().stream().mapToDouble(x -> x.volumeCapacityDm3().doubleValue()).sum();
        double target = capacity * d.type().initialUtilization, used = 0;
        long nextId = 1;
        // Neutral placement: shuffled locations, random product, no ranking strategy.
        List<WarehouseSnapshot.Location> order = new ArrayList<>(locations.values());
        Collections.shuffle(order, r);
        for (var loc : order) {
            if (used >= target) break;
            // One initial batch per location avoids incompatible initial co-location.
            double desired = Math.min(target - used, loc.volumeCapacityDm3().doubleValue());
            var p = catalog.get(r.nextInt(catalog.size()));
            int q = quantity(p, desired, loc.maxWeightKg().doubleValue());
            // Try other products if the first cannot fill the requested volume.
            for (int attempt = 0; attempt < catalog.size() && q * p.unitVolumeDm3().doubleValue() < desired * .98; attempt++) {
                var candidate = catalog.get((attempt + (int) loc.id()) % catalog.size());
                int cq = quantity(candidate, desired, loc.maxWeightKg().doubleValue());
                if (cq * candidate.unitVolumeDm3().doubleValue() > q * p.unitVolumeDm3().doubleValue()) {
                    p = candidate;
                    q = cq;
                }
            }
            if (q < 1) continue;
            var b = batch(nextId++, p, q, d.startDate().minusDays(1), expiry(r, d, d.startDate()), 0);
            initial.add(b);
            placements.put(b.id(), loc.id());
            used += b.volumeDm3().doubleValue();
        }
        int count = d.scale().arrivalCount;
        double targetIncoming = capacity * d.type().incomingVolumeRatio;
        double[] relative = new double[count];
        double sum = 0;
        List<Integer> categories = new ArrayList<>();
        for (int i = 0; i < count; i++) categories.add(i < count * .50 ? 0 : i < count * .85 ? 1 : 2);
        Collections.shuffle(categories, r);
        for (int i = 0; i < count; i++) {
            relative[i] = new double[]{55, 200, 550}[categories.get(i)] * (.8 + r.nextDouble() * .4);
            sum += relative[i];
        }
        var largest = locations.values().stream().max(Comparator.comparingDouble(l -> Math.min(l.volumeCapacityDm3().doubleValue(), l.maxWeightKg().doubleValue() / .30))).orElseThrow();
        double remaining = targetIncoming, remainingRelative = sum;
        for (int i = 0; i < count; i++) {
            double desired = remaining * relative[i] / remainingRelative;
            remainingRelative -= relative[i];
            if (i == count - 1) desired = remaining;
            desired = Math.max(0, Math.min(desired, largest.volumeCapacityDm3().doubleValue()));
            var p = catalog.get(r.nextInt(catalog.size()));
            int q = quantity(p, desired, largest.maxWeightKg().doubleValue());
            if (q == 0) {
                for (var candidate : catalog) {
                    int cq = quantity(candidate, desired, largest.maxWeightKg().doubleValue());
                    if (cq > 0) {
                        p = candidate;
                        q = cq;
                        break;
                    }
                }
            }
            if (q == 0) q = 1;
            LocalDate date = d.startDate().plusDays((long) i * 7 / count);
            var b = batch(nextId++, p, q, date, expiry(r, d, date), i + 1);
            arrivals.add(b);
            remaining -= b.volumeDm3().doubleValue();
        }
        List<DemandEvent> history = new ArrayList<>(), future = new ArrayList<>();
        Random demand = new Random(d.seed() ^ 0x5DEECE66DL);
        List<WarehouseSnapshot.Product> demandOrder = new ArrayList<>(catalog);
        Collections.shuffle(demandOrder, demand);
        for (int day = -90; day < 7; day++)
            for (int i = 0; i < demandOrder.size(); i++) {
                double share = (double) i / demandOrder.size();
                double mean = share < .2 ? 80 : share < .5 ? 10 : 2;
                int profile = i % 3;
                double factor = switch (profile) {
                    case 0 -> .7 + demand.nextDouble() * .6;
                    case 1 -> demand.nextDouble() < .35 ? 0 : 1.0 / .65;
                    default -> demand.nextDouble() < .8 ? 0 : 5;
                };
                int q = (int) Math.round(mean * factor);
                // Split daily units into positive pick events, preserving daily totals for XYZ.
                int events = Math.min(q, Math.max(1, (int) Math.round(q / 10.0)));
                for (int j = 0; j < events; j++)
                    (day < 0 ? history : future).add(new DemandEvent(demandOrder.get(i).id(), d.startDate().plusDays(day), q / events + (j < q % events ? 1 : 0)));
            }
        return new WarehouseSnapshot(d, products, locations, initial, placements, arrivals, history, future, CONFLICTS);
    }

    public Map<String, Double> realizedParameters(WarehouseSnapshot s) {
        double capacity = s.locations().values().stream().mapToDouble(l -> l.volumeCapacityDm3().doubleValue()).sum();
        double initial = s.initialStock().stream().mapToDouble(b -> b.volumeDm3().doubleValue()).sum();
        double incoming = s.arrivals().stream().mapToDouble(b -> b.volumeDm3().doubleValue()).sum();
        long shortLife = s.arrivals().stream().filter(b -> b.expiryDate() != null && java.time.temporal.ChronoUnit.DAYS.between(b.receivingDate(), b.expiryDate()) < 30).count();
        return Map.of("initialUtilization", initial / capacity, "incomingVolumeRatio", incoming / capacity, "shortShelfLifeRatio", (double) shortLife / s.arrivals().size());
    }

    private static int quantity(WarehouseSnapshot.Product p, double volume, double weight) {
        return Math.min((int) Math.floor(volume / p.unitVolumeDm3().doubleValue()), (int) Math.floor(weight / p.unitWeightKg().doubleValue()));
    }

    private static WarehouseSnapshot.Batch batch(long id, WarehouseSnapshot.Product p, int q, LocalDate date, LocalDate expiry, int seq) {
        return new WarehouseSnapshot.Batch(id, code("SIM-BATCH", id), p.id(), q, p.unitVolumeDm3().multiply(bd(q)).setScale(3), p.unitWeightKg().multiply(bd(q)).setScale(3), date, expiry, seq);
    }

    private static LocalDate expiry(Random r, ScenarioDefinition d, LocalDate date) {
        double x = r.nextDouble();
        boolean s3 = d.type() == ScenarioDefinition.Type.S3;
        if (x < (s3 ? .10 : .30)) return null;
        if (x < (s3 ? .35 : .70)) return date.plusDays(between(r, 91, 365));
        if (x < (s3 ? .60 : .90)) return date.plusDays(between(r, 31, 90));
        return date.plusDays(between(r, 8, 29));
    }

    private static int distance(int[] xy, int x, int y) {
        return Math.abs(xy[0] - x) + Math.abs(xy[1] - y);
    }

    private static AccessTier[] tiers(int[][] coords, int x, int y) {
        Integer[] ids = new Integer[coords.length];
        Arrays.setAll(ids, i -> i);
        Arrays.sort(ids, Comparator.<Integer>comparingInt(i -> distance(coords[i], x, y)).thenComparingInt(i -> i));
        AccessTier[] result = new AccessTier[ids.length];
        for (int i = 0; i < ids.length; i++)
            result[ids[i]] = i < Math.round(ids.length * .2) ? AccessTier.FAST : i < Math.round(ids.length * .5) ? AccessTier.MIDDLE : AccessTier.REMAINING;
        return result;
    }

    private static int between(Random r, int lo, int hi) {
        return lo + r.nextInt(hi - lo + 1);
    }

    private static BigDecimal bd(long n) {
        return BigDecimal.valueOf(n);
    }

    private static String code(String prefix, long id) {
        return String.format(Locale.ROOT, "%s-%06d", prefix, id);
    }

    /**
     * Version 1: UTF-8 record representation, sorted maps/conflicts, ordered lists.
     */
    public String datasetHash(WarehouseSnapshot snapshot) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
