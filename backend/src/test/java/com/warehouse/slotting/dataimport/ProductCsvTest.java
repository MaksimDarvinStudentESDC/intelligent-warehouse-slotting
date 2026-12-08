package com.warehouse.slotting.dataimport;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ProductCsvTest {
    private static final String HEADER =
            "sku,name,length_mm,width_mm,height_mm,unit_weight_kg,outbound_flow,compat_group_code,shelf_life_days";

    @Test
    void reportsPhysicalLinesAfterMultilineNameAndKeepsValidRows() {
        var rows = ProductCsv.parse("\uFEFF" + HEADER + "\r\n"
                + "A,\"First,\r\nsecond\",100,100,100,0.250,picking,,\r\n"
                + "B,Invalid,100,100,100,-1,shipping,,\r\n"
                + "C,Valid,100,100,100,2,shipping,FOOD,15\r\n");
        assertEquals(2, rows.get(0).line());
        assertEquals("First,\r\nsecond", rows.get(0).product().name());
        assertEquals(new BigDecimal("1.000000"), rows.get(0).product().volume());
        assertEquals(4, rows.get(1).line());
        assertTrue(rows.get(1).error().contains("unit_weight_kg"));
        assertEquals(5, rows.get(2).line());
        assertEquals("FOOD", rows.get(2).product().group());
    }

    @Test
    void rejectsWrongHeaderAndMalformedQuotesBeforeImport() {
        assertThrows(IllegalArgumentException.class, () -> ProductCsv.parse("sku,name\nA,B\n"));
        assertThrows(IllegalArgumentException.class, () -> ProductCsv.parse(HEADER + "\nA,\"open"));
    }
}
