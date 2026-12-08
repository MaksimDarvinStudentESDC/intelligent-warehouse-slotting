package com.warehouse.slotting.dataimport;

import java.time.LocalDate;
import java.util.List;

final class OutboundHistoryCsv {
    private static final List<String> HEADER = List.of("sku", "event_date", "quantity", "picks_count");

    record Movement(String sku, LocalDate date, int quantity, int picksCount) {}

    static List<ProductCsv.Row<Movement>> parse(String text) {
        return ProductCsv.parse(text, HEADER, row -> new Movement(
                ProductCsv.required(row.get(0), "sku", 64),
                ProductCsv.date(row.get(1), "event_date"),
                ProductCsv.positiveInteger(row.get(2), "quantity"),
                ProductCsv.positiveInteger(row.get(3), "picks_count")));
    }
}
