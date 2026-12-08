package com.warehouse.slotting.dataimport;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BatchCsvTest {
    @Test
    void acceptsOptionalExpiryAndReportsInvalidDatesAndQuantityByLine() {
        var rows = BatchCsv.parse("""
                batch_code,sku,quantity,receiving_date,expiry_date
                A,SKU,2,2026-12-05,
                B,SKU,1,2026-02-29,
                C,SKU,1,2026-12-05,2026-12-05
                D,SKU,0,2026-12-05,
                E,SKU,3,2026-12-05,2026-12-06
                """);
        assertNull(rows.get(0).product().expiryDate());
        assertEquals(3, rows.get(1).line());
        assertTrue(rows.get(1).error().contains("receiving_date"));
        assertTrue(rows.get(2).error().contains("must be after"));
        assertTrue(rows.get(3).error().contains("quantity"));
        assertEquals(LocalDate.of(2026, 12, 6), rows.get(4).product().expiryDate());
    }
}
