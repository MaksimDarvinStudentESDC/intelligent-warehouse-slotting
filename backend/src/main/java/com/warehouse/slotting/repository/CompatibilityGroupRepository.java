package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.CompatibilityGroup;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompatibilityGroupRepository extends JpaRepository<CompatibilityGroup, Long> {
    Optional<CompatibilityGroup> findByIdAndWarehouseId(Long id, Long warehouseId);
    List<CompatibilityGroup> findByWarehouseIdOrderByCodeAscIdAsc(Long warehouseId);
}
