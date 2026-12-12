package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.JoinType;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import jakarta.persistence.criteria.Predicate;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long>,
        JpaSpecificationExecutor<StockMovement> {

    interface FilterOption {
        Long getId();
        String getLabel();
    }

    @Query("""
            select distinct p.id as id, concat(concat(p.sku, ' — '), p.name) as label
            from StockMovement m join m.batch b join b.product p
            where m.warehouse.id = :warehouseId order by label, id
            """)
    List<FilterOption> findProductOptions(@Param("warehouseId") Long warehouseId);

    @Query("""
            select l.id as id, l.code as label from Location l
            where l.warehouse.id = :warehouseId and exists (
                select m.id from StockMovement m where m.warehouse.id = :warehouseId
                    and (m.fromLocation = l or m.toLocation = l)
            )
            order by l.code, l.id
            """)
    List<FilterOption> findLocationOptions(@Param("warehouseId") Long warehouseId);

    default Page<StockMovement> findHistory(Long warehouseId, Long productId,
            Long locationId, OffsetDateTime from, OffsetDateTime to, Pageable pageable) {
        java.util.Objects.requireNonNull(warehouseId, "warehouseId");
        Specification<StockMovement> filters = (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(cb.equal(root.get("warehouse").get("id"), warehouseId));
            if (productId != null) {
                predicates.add(cb.equal(root.get("batch").get("product").get("id"), productId));
            }
            if (locationId != null) {
                var source = root.join("fromLocation", JoinType.LEFT);
                predicates.add(cb.or(cb.equal(source.get("id"), locationId),
                        cb.equal(root.get("toLocation").get("id"), locationId)));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<OffsetDateTime>get("performedAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.<OffsetDateTime>get("performedAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(filters, pageable);
    }
}
