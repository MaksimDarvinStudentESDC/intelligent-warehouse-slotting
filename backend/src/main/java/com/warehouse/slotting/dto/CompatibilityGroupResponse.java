package com.warehouse.slotting.dto;

import com.warehouse.slotting.entity.CompatibilityGroup;

public record CompatibilityGroupResponse(Long id, String code, String name) {
    public static CompatibilityGroupResponse from(CompatibilityGroup group) {
        return new CompatibilityGroupResponse(group.getId(), group.getCode(), group.getName());
    }
}
