package com.warehouse.slotting.dataimport;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class WarehouseStructureCsv {
    private static final List<String> ZONE_HEADER = List.of(
            "code", "name", "zone_type", "tier_to_picking", "tier_to_shipping");
    private static final List<String> LOCATION_HEADER = List.of(
            "code", "zone_code", "volume_capacity_dm3", "max_weight_kg",
            "max_length_mm", "max_width_mm", "max_height_mm",
            "distance_to_receiving_m", "distance_to_picking_m", "distance_to_shipping_m");
    private static final Set<String> TYPES = Set.of("receiving", "picking", "shipping", "storage");
    private static final Set<String> TIERS = Set.of("fast", "middle", "remaining");

    record Zone(String code, String name, String type, String pickingTier, String shippingTier) {}
    record Location(String code, String zoneCode, BigDecimal volume, BigDecimal weight,
                    int length, int width, int height, BigDecimal receiving, BigDecimal picking,
                    BigDecimal shipping) {}

    static List<ProductCsv.Row<Zone>> zones(String text) {
        return ProductCsv.parse(text, ZONE_HEADER, row -> {
            String type = normalize(row.get(2));
            if (!TYPES.contains(type)) {
                throw new IllegalArgumentException("zone_type must be receiving, picking, shipping or storage");
            }
            String pickingTier = normalize(row.get(3));
            String shippingTier = normalize(row.get(4));
            if (type.equals("storage")) {
                if (!TIERS.contains(pickingTier) || !TIERS.contains(shippingTier)) {
                    throw new IllegalArgumentException("Storage tiers must be fast, middle or remaining");
                }
            } else if (!pickingTier.isEmpty() || !shippingTier.isEmpty()) {
                throw new IllegalArgumentException("Access tiers are allowed only for storage zones");
            }
            return new Zone(ProductCsv.required(row.get(0), "code", 32),
                    ProductCsv.required(row.get(1), "name", 128), type,
                    pickingTier.isEmpty() ? null : pickingTier, shippingTier.isEmpty() ? null : shippingTier);
        });
    }

    static List<ProductCsv.Row<Location>> locations(String text) {
        return ProductCsv.parse(text, LOCATION_HEADER, row -> new Location(
                ProductCsv.required(row.get(0), "code", 32),
                ProductCsv.required(row.get(1), "zone_code", 32),
                decimal(row.get(2), LOCATION_HEADER.get(2), 9, 3, true),
                decimal(row.get(3), LOCATION_HEADER.get(3), 9, 3, true),
                ProductCsv.positiveInteger(row.get(4), LOCATION_HEADER.get(4)),
                ProductCsv.positiveInteger(row.get(5), LOCATION_HEADER.get(5)),
                ProductCsv.positiveInteger(row.get(6), LOCATION_HEADER.get(6)),
                decimal(row.get(7), LOCATION_HEADER.get(7), 8, 2, false),
                decimal(row.get(8), LOCATION_HEADER.get(8), 8, 2, false),
                decimal(row.get(9), LOCATION_HEADER.get(9), 8, 2, false)));
    }

    private static String normalize(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    private static BigDecimal decimal(String raw, String field, int integerDigits, int fractionDigits,
                                      boolean positive) {
        String value = raw.strip();
        String pattern = "[0-9]{1," + integerDigits + "}(\\.[0-9]{1," + fractionDigits + "})?";
        if (!value.matches(pattern)) {
            throw new IllegalArgumentException(field + " must be a non-negative decimal with up to "
                    + integerDigits + " integer and " + fractionDigits + " fractional digits");
        }
        BigDecimal number = new BigDecimal(value);
        if (positive && number.signum() == 0) {
            throw new IllegalArgumentException(field + " must be greater than zero");
        }
        return number;
    }
}
