package com.warehouse.slotting.dataimport;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class OutboundHistoryCsvTest {
    @Test
    void parsesDailyHistoryAndReportsInvalidFieldsByLine() {
        var rows = OutboundHistoryCsv.parse("""
                sku,event_date,quantity,picks_count
                A,2026-12-03,12,3
                A,2026-02-29,8,2
                A,2026-12-04,0,2
                A,2026-12-04,8,-2
                A,2026-12-04,8,2
                """);
        assertEquals(new OutboundHistoryCsv.Movement("A", LocalDate.of(2026, 12, 3), 12, 3),
                rows.get(0).product());
        assertEquals(3, rows.get(1).line());
        assertTrue(rows.get(1).error().contains("event_date"));
        assertTrue(rows.get(2).error().contains("quantity"));
        assertTrue(rows.get(3).error().contains("picks_count"));
        assertEquals(2, rows.get(4).product().picksCount());
    }
}
