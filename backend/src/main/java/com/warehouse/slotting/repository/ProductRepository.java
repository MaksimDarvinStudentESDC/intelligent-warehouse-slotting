package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.Product;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long> {
    boolean existsByWarehouseIdAndSku(Long warehouseId, String sku);
    List<Product> findByWarehouseIdAndArchivedFalse(Long warehouseId);
    @Query(value = """
            select p.* from products p join warehouses w on w.id = p.warehouse_id
            where w.kind = 'live' and not p.is_archived order by p.sku
            """, nativeQuery = true)
    List<Product> findActiveLiveProducts();
}
