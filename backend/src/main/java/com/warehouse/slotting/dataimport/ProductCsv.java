package com.warehouse.slotting.dataimport;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;

final class ProductCsv {
    private static final List<String> HEADER = List.of(
            "sku", "name", "length_mm", "width_mm", "height_mm", "unit_weight_kg",
            "outbound_flow", "compat_group_code", "shelf_life_days"
    );

    record Product(String sku, String name, int length, int width, int height,
                   BigDecimal volume, BigDecimal weight, String flow, String group, Integer shelfLife) {}
    record Row<T>(long line, T product, String error) {}

    static List<Row<Product>> parse(String text) {
        return parse(text, HEADER, ProductCsv::product);
    }

    static <T> List<Row<T>> parse(String text, List<String> header, Function<CSVRecord, T> decode) {
        String csv = text.startsWith("\uFEFF") ? text.substring(1) : text;
        int[] lineStarts = lineStarts(csv);
        List<Row<T>> rows = new ArrayList<>();
        try (var parser = CSVFormat.RFC4180.parse(new StringReader(csv))) {
            var records = parser.iterator();
            if (!records.hasNext() || !records.next().toList().equals(header)) {
                throw new IllegalArgumentException("Expected CSV header: " + String.join(",", header));
            }
            while (records.hasNext()) {
                CSVRecord record = records.next();
                int index = Arrays.binarySearch(lineStarts, Math.toIntExact(record.getCharacterPosition()));
                long line = index >= 0 ? index + 1L : -index - 1L;
                try {
                    if (record.size() != header.size()) {
                        throw new IllegalArgumentException("Expected " + header.size() + " columns");
                    }
                    for (String value : record) {
                        if (value.indexOf(0) >= 0) throw new IllegalArgumentException("Row contains a null character");
                    }
                    rows.add(new Row<>(line, decode.apply(record), null));
                } catch (IllegalArgumentException ex) {
                    rows.add(new Row<>(line, null, ex.getMessage()));
                }
            }
        } catch (IOException | UncheckedIOException ex) {
            throw new IllegalArgumentException("Malformed CSV: " + ex.getMessage(), ex);
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("CSV contains no data rows");
        return rows;
    }

    private static int[] lineStarts(String csv) {
        var starts = new ArrayList<Integer>();
        starts.add(0);
        for (int i = 0; i < csv.length(); i++) {
            if (csv.charAt(i) == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
            if (csv.charAt(i) == '\n' || csv.charAt(i) == '\r') starts.add(i + 1);
        }
        return starts.stream().mapToInt(Integer::intValue).toArray();
    }

    private static Product product(CSVRecord row) {
        String sku = required(row, 0, 64);
        String name = required(row, 1, 255);
        int length = positiveInteger(row, 2);
        int width = positiveInteger(row, 3);
        int height = positiveInteger(row, 4);
        BigDecimal volume = BigDecimal.valueOf(length).multiply(BigDecimal.valueOf(width))
                .multiply(BigDecimal.valueOf(height)).movePointLeft(6);
        if (volume.precision() > 14) throw new IllegalArgumentException("Product volume exceeds the storage limit");
        BigDecimal weight = weight(row.get(5).strip());
        String flow = row.get(6).strip().toLowerCase(Locale.ROOT);
        if (!flow.equals("picking") && !flow.equals("shipping")) {
            throw new IllegalArgumentException("outbound_flow must be picking or shipping");
        }
        String group = row.get(7).strip();
        if (group.length() > 32) throw new IllegalArgumentException("compat_group_code exceeds 32 characters");
        Integer shelfLife = row.get(8).isBlank() ? null : positiveInteger(row, 8);
        return new Product(sku, name, length, width, height, volume, weight, flow,
                group.isEmpty() ? null : group, shelfLife);
    }

    private static String required(CSVRecord row, int field, int maxLength) {
        return required(row.get(field), HEADER.get(field), maxLength);
    }

    static String required(String raw, String field, int maxLength) {
        String value = raw.strip();
        if (value.isEmpty() || value.length() > maxLength) {
            throw new IllegalArgumentException(field + " must have 1–" + maxLength + " characters");
        }
        return value;
    }

    private static int positiveInteger(CSVRecord row, int field) {
        return positiveInteger(row.get(field), HEADER.get(field));
    }

    static int positiveInteger(String raw, String field) {
        try {
            int value = Integer.parseInt(raw.strip());
            if (value > 0) return value;
        } catch (NumberFormatException ignored) {
            // Report the field name below.
        }
        throw new IllegalArgumentException(field + " must be a positive integer");
    }

    static LocalDate date(String raw, String field) {
        String value = raw.strip();
        if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && !value.startsWith("0000")) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException ignored) {
                // Report the field name below.
            }
        }
        throw new IllegalArgumentException(field + " must be a valid date in YYYY-MM-DD format");
    }

    private static BigDecimal weight(String value) {
        if (!value.matches("[0-9]{1,7}(\\.[0-9]{1,3})?")) {
            throw new IllegalArgumentException("unit_weight_kg must have up to 7 integer and 3 decimal digits");
        }
        BigDecimal weight = new BigDecimal(value);
        if (weight.signum() <= 0) throw new IllegalArgumentException("unit_weight_kg must be positive");
        return weight;
    }
}
