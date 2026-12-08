package com.warehouse.slotting.dataimport;

import java.time.LocalDate;
import java.util.List;

final class BatchCsv {
    private static final List<String> HEADER =
            List.of("batch_code", "sku", "quantity", "receiving_date", "expiry_date");

    record Batch(String code, String sku, int quantity, LocalDate receivingDate, LocalDate expiryDate) {}

    static List<ProductCsv.Row<Batch>> parse(String text) {
        return ProductCsv.parse(text, HEADER, row -> {
            String code = ProductCsv.required(row.get(0), "batch_code", 64);
            String sku = ProductCsv.required(row.get(1), "sku", 64);
            int quantity = ProductCsv.positiveInteger(row.get(2), "quantity");
            LocalDate receiving = ProductCsv.date(row.get(3), "receiving_date");
            LocalDate expiry = row.get(4).isBlank() ? null : ProductCsv.date(row.get(4), "expiry_date");
            if (expiry != null && !expiry.isAfter(receiving)) {
                throw new IllegalArgumentException("expiry_date must be after receiving_date");
            }
            return new Batch(code, sku, quantity, receiving, expiry);
        });
    }
}
