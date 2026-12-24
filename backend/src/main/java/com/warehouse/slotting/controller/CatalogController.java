package com.warehouse.slotting.controller;

import com.warehouse.slotting.dto.*;
import com.warehouse.slotting.service.CatalogService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController @RequestMapping("/api")
public class CatalogController {
 private final CatalogService service;
 public CatalogController(CatalogService service){this.service=service;}
 @GetMapping("/products") public List<CatalogService.ActiveProduct> activeProducts(){return service.activeProducts();}
 @PostMapping("/products") public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody CreateProductRequest req){return ResponseEntity.status(HttpStatus.CREATED).body(service.createProduct(req));}
 @GetMapping("/products/catalog")
 public List<ProductDetailsResponse> productCatalog() {
     return service.productCatalog();
 }

 @GetMapping("/warehouses/{warehouseId}/compatibility-groups")
 public List<CompatibilityGroupResponse> compatibilityGroups(@PathVariable Long warehouseId) {
     return service.compatibilityGroups(warehouseId);
 }

 @PutMapping("/products/{productId}")
 public ProductDetailsResponse updateProduct(@PathVariable Long productId,
                                             @Valid @RequestBody UpdateProductRequest request) {
     return service.updateProduct(productId, request);
 }

 @PostMapping("/products/{productId}/archive")
 public ProductDetailsResponse archiveProduct(@PathVariable Long productId) {
     return service.archiveProduct(productId);
 }

 @PostMapping("/batches") public ResponseEntity<BatchResponse> createBatch(@Valid @RequestBody CreateBatchRequest req){return ResponseEntity.status(HttpStatus.CREATED).body(service.createBatch(req));}
 @PutMapping("/batches/{batchId}")
 public BatchResponse updateBatch(@PathVariable Long batchId,
                                  @Valid @RequestBody UpdateBatchRequest request) {
     return service.updateBatch(batchId, request);
 }

 @GetMapping("/warehouses/{warehouseId}/batches") public List<BatchResponse> batches(@PathVariable Long warehouseId){return service.batches(warehouseId);}
}
