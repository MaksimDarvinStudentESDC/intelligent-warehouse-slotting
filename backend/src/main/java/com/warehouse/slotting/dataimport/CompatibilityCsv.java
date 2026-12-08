package com.warehouse.slotting.dataimport;

import java.util.List;

final class CompatibilityCsv {
    private static final List<String> GROUP_HEADER = List.of("code", "name");
    private static final List<String> CONFLICT_HEADER = List.of("group_a_code", "group_b_code");

    record Group(String code, String name) {}
    record Conflict(String groupA, String groupB) {}

    static List<ProductCsv.Row<Group>> groups(String text) {
        return ProductCsv.parse(text, GROUP_HEADER, row -> new Group(
                ProductCsv.required(row.get(0), "code", 32),
                ProductCsv.required(row.get(1), "name", 128)));
    }

    static List<ProductCsv.Row<Conflict>> conflicts(String text) {
        return ProductCsv.parse(text, CONFLICT_HEADER, row -> {
            String groupA = ProductCsv.required(row.get(0), "group_a_code", 32);
            String groupB = ProductCsv.required(row.get(1), "group_b_code", 32);
            if (groupA.equals(groupB)) {
                throw new IllegalArgumentException("A compatibility conflict requires two different groups");
            }
            return new Conflict(groupA, groupB);
        });
    }
}
