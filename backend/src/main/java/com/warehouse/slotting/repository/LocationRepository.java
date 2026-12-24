package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.Location;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface LocationRepository extends JpaRepository<Location, Long> {
    @EntityGraph(attributePaths = "zone")
    List<Location> findByWarehouseIdAndIsActiveTrue(Long warehouseId);

    /**
     * Physical prefilter for recommendations only; location storage type is guaranteed
     * by chk_locations_in_storage_zone and checked again by HardConstraintsService.
     * Exact numeric capacity boundaries and horizontal rotation match HardConstraintEvaluator.
     * Fetch the zone in the same query, so ranking does not trigger a query per location.
     */
    @Query("""
            select l from Location l
            join fetch l.zone
            where l.warehouse.id = :warehouseId
              and l.isActive = true
              and l.volumeCapacityDm3 - l.occupiedVolumeDm3 >= :batchVolume
              and l.maxWeightKg - l.occupiedWeightKg >= :batchWeight
              and l.maxHeightMm >= :productHeight
              and (
                   (l.maxLengthMm >= :productLength and l.maxWidthMm >= :productWidth)
                or (l.maxLengthMm >= :productWidth and l.maxWidthMm >= :productLength)
              )
            """)
    List<Location> findPhysicallyFeasibleCandidates(
            @Param("warehouseId") Long warehouseId,
            @Param("batchVolume") BigDecimal batchVolume,
            @Param("batchWeight") BigDecimal batchWeight,
            @Param("productLength") int productLength,
            @Param("productWidth") int productWidth,
            @Param("productHeight") int productHeight);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Location e where e.id = :id")
    Optional<Location> findByIdForUpdate(@Param("id") Long id);
}
