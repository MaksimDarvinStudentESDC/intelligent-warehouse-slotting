package com.warehouse.slotting.service;

import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.repository.*;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.dto.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class CatalogService {
 private static final BigDecimal PRODUCT_VOLUME_LIMIT = new BigDecimal("100000000");
 private static final BigDecimal BATCH_TOTAL_LIMIT = new BigDecimal("1000000000");
 private final WarehouseRepository warehouses;private final CompatibilityGroupRepository groups;private final ProductRepository products;private final BatchRepository batches;
 public CatalogService(WarehouseRepository warehouses,CompatibilityGroupRepository groups,ProductRepository products,BatchRepository batches){this.warehouses=warehouses;this.groups=groups;this.products=products;this.batches=batches;}
 @Transactional public ProductResponse createProduct(CreateProductRequest q){
  Warehouse w=warehouses.findById(q.warehouseId()).orElseThrow(()->new UseCaseException(UseCaseException.Kind.NOT_FOUND,"Warehouse not found"));
  if(products.existsByWarehouseIdAndSku(q.warehouseId(),q.sku()))throw new UseCaseException(UseCaseException.Kind.CONFLICT,"SKU already exists in warehouse");
  CompatibilityGroup group=resolveGroup(q.compatibilityGroupId(),q.warehouseId());
  Product product = new Product(w,q.sku(),q.name(),q.lengthMm(),q.widthMm(),q.heightMm(),q.unitWeightKg(),group,q.shelfLifeDays(),q.outboundFlow());
  validateProductVolume(product);
  return ProductResponse.from(products.saveAndFlush(product));
 }
 @Transactional
 public ProductDetailsResponse updateProduct(Long productId, UpdateProductRequest request) {
     Product product = lockProduct(productId);
     if (product.isArchived()) {
         throw new UseCaseException(UseCaseException.Kind.CONFLICT, "Archived product cannot be edited");
     }
     Long warehouseId = product.getWarehouse().getId();
     CompatibilityGroup group = resolveGroup(request.compatibilityGroupId(), warehouseId);
     product.updateDetails(request.sku(), request.name(), request.lengthMm(), request.widthMm(),
             request.heightMm(), request.unitWeightKg(), group, request.shelfLifeDays(), request.outboundFlow());
     validateProductVolume(product);
     try {
         products.flush();
     } catch (DataIntegrityViolationException ex) {
         if (ex.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
             throw new UseCaseException(UseCaseException.Kind.CONFLICT, "SKU already exists in warehouse");
         }
         throw ex;
     }
     return ProductDetailsResponse.from(product);
 }

 @Transactional
 public ProductDetailsResponse archiveProduct(Long productId) {
     Product product = lockProduct(productId);
     product.setArchived(true);
     return ProductDetailsResponse.from(product);
 }

 private static void validateProductVolume(Product product) {
     if (product.getUnitVolumeDm3().compareTo(PRODUCT_VOLUME_LIMIT) >= 0) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Product volume exceeds the supported limit");
     }
 }

 private static void validateBatchTotals(Batch batch) {
     // Check the rounded values that will be stored in PostgreSQL numeric(12,3).
     if (batch.getVolumeDm3().signum() <= 0 || batch.getWeightKg().signum() <= 0) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Batch volume and weight must remain positive after rounding");
     }
     if (batch.getVolumeDm3().compareTo(BATCH_TOTAL_LIMIT) >= 0
             || batch.getWeightKg().compareTo(BATCH_TOTAL_LIMIT) >= 0) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Batch volume or weight exceeds the supported limit");
     }
 }

 private Product lockProduct(Long productId) {
     return products.findByIdForUpdate(productId)
             .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Product not found"));
 }

 private CompatibilityGroup resolveGroup(Long groupId, Long warehouseId) {
     return groupId == null ? null : groups.findByIdAndWarehouseId(groupId, warehouseId)
             .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.INVALID_INPUT,
                     "Compatibility group not found in warehouse"));
 }

 private static UseCaseException duplicateBatchCode() {
     return new UseCaseException(UseCaseException.Kind.CONFLICT, "Batch code already exists in warehouse");
 }

 private static RuntimeException translateBatchViolation(DataIntegrityViolationException ex) {
     // V1 creates an unnamed unique index. PostgreSQL reports its name independently of locale.
     if (ex.getMostSpecificCause() instanceof PSQLException pg && "23505".equals(pg.getSQLState())) {
         var detail = pg.getServerErrorMessage();
         if (detail != null && "batches".equals(detail.getTable())
                 && "batches_warehouse_id_batch_code_idx".equals(detail.getConstraint())) {
             return duplicateBatchCode();
         }
     }
     return ex;
 }

 @Transactional
 public BatchResponse createBatch(CreateBatchRequest q) {
     Product product = lockProduct(q.productId());
     if (product.isArchived()) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Archived product cannot receive batches");
     }
     if (q.expiryDate() != null && !q.expiryDate().isAfter(q.receivingDate())) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Expiry date must be after receiving date");
     }
     if (batches.existsByWarehouseIdAndBatchCode(product.getWarehouse().getId(), q.batchCode())) {
         throw duplicateBatchCode();
     }
     Batch batch = new Batch(product, q.batchCode(), q.quantity(), q.receivingDate(), q.expiryDate());
     validateBatchTotals(batch);
     try {
         return BatchResponse.from(batches.saveAndFlush(batch));
     } catch (DataIntegrityViolationException ex) {
         throw translateBatchViolation(ex);
     }
 }
 @Transactional
 public BatchResponse updateBatch(Long batchId, UpdateBatchRequest request) {
     Batch batch = batches.findByIdForUpdate(batchId)
             .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Batch not found"));
     if (batch.getStatus() != BatchStatus.AWAITING_PUTAWAY
             || batch.getCurrentLocation() != null || batch.getPlacedAt() != null) {
         throw new UseCaseException(UseCaseException.Kind.CONFLICT, "BATCH_NOT_AWAITING_PUTAWAY");
     }
     if (batch.getWarehouse().getKind() != WarehouseKind.LIVE) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Only live warehouse batches can be edited");
     }
     if (request.expiryDate() != null && !request.expiryDate().isAfter(request.receivingDate())) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Expiry date must be after receiving date");
     }

     Product product = lockProduct(request.productId());
     Long warehouseId = batch.getWarehouse().getId();
     if (!warehouseId.equals(product.getWarehouse().getId())) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Product belongs to another warehouse");
     }
     if (product.isArchived() && !product.getId().equals(batch.getProduct().getId())) {
         throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Archived product cannot be assigned");
     }

     String code = request.batchCode().strip();
     if (batches.existsByWarehouseIdAndBatchCodeAndIdNot(warehouseId, code, batchId)) {
         throw duplicateBatchCode();
     }
     batch.updateDetails(product, code, request.quantity(), request.receivingDate(), request.expiryDate());
     validateBatchTotals(batch);
     try {
         batches.flush();
     } catch (DataIntegrityViolationException ex) {
         throw translateBatchViolation(ex);
     }
     return BatchResponse.from(batch);
 }

 @Transactional(readOnly=true) public java.util.List<BatchResponse> batches(Long warehouseId){return batches.findByWarehouseId(warehouseId).stream().map(BatchResponse::from).toList();}
 @Transactional(readOnly = true)
 public java.util.List<CompatibilityGroupResponse> compatibilityGroups(Long warehouseId) {
     if (!warehouses.existsById(warehouseId)) {
         throw new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Warehouse not found");
     }
     return groups.findByWarehouseIdOrderByCodeAscIdAsc(warehouseId).stream()
             .map(CompatibilityGroupResponse::from).toList();
 }

 @Transactional(readOnly = true)
 public java.util.List<ProductDetailsResponse> productCatalog() {
     return products.findActiveLiveProducts().stream().map(ProductDetailsResponse::from).toList();
 }

 public record ActiveProduct(Long id, String sku, String name, Long warehouseId) {}
 @Transactional(readOnly=true) public java.util.List<ActiveProduct> activeProducts(){
  return products.findActiveLiveProducts().stream()
      .map(p -> new ActiveProduct(p.getId(), p.getSku(), p.getName(), p.getWarehouse().getId())).toList();
 }
}
