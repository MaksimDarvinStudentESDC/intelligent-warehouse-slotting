package com.warehouse.slotting.dto;

import com.warehouse.slotting.entity.OutboundFlow;
import com.warehouse.slotting.entity.Product;

import java.math.BigDecimal;

public record ProductDetailsResponse(
        Long id, Long warehouseId, String sku, String name,
        int lengthMm, int widthMm, int heightMm, BigDecimal unitVolumeDm3, BigDecimal unitWeightKg,
        Long compatibilityGroupId, Integer shelfLifeDays, OutboundFlow outboundFlow, boolean archived
) {
    public static ProductDetailsResponse from(Product product) {
        var group = product.getCompatibilityGroup();
        return new ProductDetailsResponse(product.getId(), product.getWarehouse().getId(),
                product.getSku(), product.getName(), product.getLengthMm(), product.getWidthMm(),
                product.getHeightMm(), product.getUnitVolumeDm3(), product.getUnitWeightKg(),
                group == null ? null : group.getId(), product.getShelfLifeDays(),
                product.getOutboundFlow(), product.isArchived());
    }
}
