package com.warehouse.slotting.dataimport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CompatibilityCsvTest {
    @Test
    void reportsMissingGroupFieldsByLine() {
        var rows = CompatibilityCsv.groups("""
                code,name
                FOOD,Food
                CLEAN,
                PACK,Packaging
                """);
        assertEquals("FOOD", rows.get(0).product().code());
        assertEquals(3, rows.get(1).line());
        assertTrue(rows.get(1).error().contains("name"));
        assertEquals("PACK", rows.get(2).product().code());
    }

    @Test
    void rejectsSelfConflictsAndBlankEndpoint() {
        var rows = CompatibilityCsv.conflicts("""
                group_a_code,group_b_code
                FOOD,CLEAN
                FOOD, FOOD
                ,CLEAN
                """);
        assertEquals("CLEAN", rows.get(0).product().groupB());
        assertEquals(3, rows.get(1).line());
        assertTrue(rows.get(1).error().contains("different groups"));
        assertTrue(rows.get(2).error().contains("group_a_code"));
    }
}
