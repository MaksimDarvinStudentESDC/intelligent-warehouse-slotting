package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.Product;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    boolean existsByWarehouseIdAndSku(Long warehouseId, String sku);
    List<Product> findByWarehouseIdAndArchivedFalse(Long warehouseId);
    @Query(value = """
            select p.* from products p join warehouses w on w.id = p.warehouse_id
            where w.kind = 'live' and not p.is_archived order by p.sku
            """, nativeQuery = true)
    List<Product> findActiveLiveProducts();
}
