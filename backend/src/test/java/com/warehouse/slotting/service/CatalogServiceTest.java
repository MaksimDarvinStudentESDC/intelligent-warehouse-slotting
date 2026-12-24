package com.warehouse.slotting.service;

import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.dto.CreateBatchRequest;
import com.warehouse.slotting.dto.CreateProductRequest;
import com.warehouse.slotting.dto.UpdateProductRequest;
import com.warehouse.slotting.dto.UpdateBatchRequest;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.CompatibilityGroup;
import com.warehouse.slotting.entity.OutboundFlow;
import com.warehouse.slotting.entity.Product;
import com.warehouse.slotting.entity.Warehouse;
import com.warehouse.slotting.entity.WarehouseKind;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.CompatibilityGroupRepository;
import com.warehouse.slotting.repository.ProductRepository;
import com.warehouse.slotting.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    @Mock private WarehouseRepository warehouses;
    @Mock private CompatibilityGroupRepository groups;
    @Mock private ProductRepository products;
    @Mock private BatchRepository batches;
    @InjectMocks private CatalogService service;

    private Warehouse warehouse;
    private Product product;

    @BeforeEach
    void setUp() {
        warehouse = mock(Warehouse.class);
        product = new Product(
                warehouse, "DEMO-001", "Demo Product",
                200, 150, 100, new BigDecimal("1.5"),
                null, 180, OutboundFlow.PICKING
        );
    }

    private CreateProductRequest productRequest(Long groupId) {
        return new CreateProductRequest(
                1L, "DEMO-002", "Second Product",
                200, 150, 100, new BigDecimal("1.5"),
                groupId, 180, OutboundFlow.PICKING
        );
    }

    private CreateBatchRequest batchRequest(String code, LocalDate expiry) {
        return new CreateBatchRequest(
                1L, code, 100, LocalDate.of(2026, 11, 20), expiry
        );
    }

    @Test
    void listsCompatibilityGroupsForRequestedWarehouse() {
        when(warehouses.existsById(1L)).thenReturn(true);
        var group = mock(CompatibilityGroup.class);
        when(group.getId()).thenReturn(9L);
        when(group.getCode()).thenReturn("FOOD");
        when(group.getName()).thenReturn("Food products");
        when(groups.findByWarehouseIdOrderByCodeAscIdAsc(1L)).thenReturn(java.util.List.of(group));
        assertEquals(java.util.List.of(new com.warehouse.slotting.dto.CompatibilityGroupResponse(
                9L, "FOOD", "Food products")), service.compatibilityGroups(1L));
        verify(groups).findByWarehouseIdOrderByCodeAscIdAsc(1L);
    }

    @Test
    void compatibilityGroupsRejectUnknownWarehouse() {
        var error = assertThrows(UseCaseException.class, () -> service.compatibilityGroups(999L));
        assertEquals(UseCaseException.Kind.NOT_FOUND, error.kind());
        verifyNoInteractions(groups);
    }

    @Test
    void compatibilityGroupsReturnEmptyListForWarehouseWithoutGroups() {
        when(warehouses.existsById(1L)).thenReturn(true);
        assertTrue(service.compatibilityGroups(1L).isEmpty());
    }

    @Test
    void createProduct_savesProductAndCalculatesUnitVolume() {
        when(warehouses.findById(1L)).thenReturn(Optional.of(warehouse));
        when(products.saveAndFlush(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.createProduct(productRequest(null));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(products).saveAndFlush(captor.capture());
        Product saved = captor.getValue();
        assertEquals("DEMO-002", saved.getSku());
        assertEquals(0, new BigDecimal("3.000000").compareTo(saved.getUnitVolumeDm3()));
        assertEquals(0, new BigDecimal("1.5").compareTo(saved.getUnitWeightKg()));
    }

    @Test
    void createProduct_rejectsVolumeAtDatabaseLimitBeforeSaving() {
        when(warehouses.findById(1L)).thenReturn(Optional.of(warehouse));
        var request = new CreateProductRequest(1L, "TOO-LARGE", "Large product",
                100_000, 100_000, 10_000, BigDecimal.ONE, null, null, OutboundFlow.PICKING);

        var error = assertThrows(UseCaseException.class, () -> service.createProduct(request));
        assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
        assertEquals("Product volume exceeds the supported limit", error.getMessage());
        verify(products, never()).saveAndFlush(any(Product.class));
    }

    @ParameterizedTest
    @CsvSource({
            "200, 200, 100, 1.500, 250000000, Batch volume or weight exceeds the supported limit",
            "100, 100, 100, 10.000, 100000000, Batch volume or weight exceeds the supported limit",
            "1, 1, 1, 1.000, 1, Batch volume and weight must remain positive after rounding"
    })
    void createBatch_rejectsUnrepresentableTotalsBeforeSaving(int length, int width, int height,
                                                               BigDecimal weight, int quantity, String message) {
        Product item = new Product(warehouse, "BOUNDARY", "Boundary product",
                length, width, height, weight, null, null, OutboundFlow.PICKING);
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        when(warehouse.getId()).thenReturn(1L);
        var request = new CreateBatchRequest(1L, "BOUNDARY", quantity, LocalDate.of(2026, 12, 1), null);

        var error = assertThrows(UseCaseException.class, () -> service.createBatch(request));
        assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
        assertEquals(message, error.getMessage());
        verify(batches, never()).saveAndFlush(any(Batch.class));
    }

    @Test
    void createProduct_rejectsDuplicateSku() {
        when(warehouses.findById(1L)).thenReturn(Optional.of(warehouse));
        when(products.existsByWarehouseIdAndSku(1L, "DEMO-002")).thenReturn(true);

        UseCaseException exception = assertThrows(
                UseCaseException.class,
                () -> service.createProduct(productRequest(null))
        );
        assertEquals(UseCaseException.Kind.CONFLICT, exception.kind());
        verify(products, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void createProduct_rejectsUnknownCompatibilityGroup() {
        when(warehouses.findById(1L)).thenReturn(Optional.of(warehouse));
        when(groups.findByIdAndWarehouseId(999999L, 1L)).thenReturn(Optional.empty());

        UseCaseException exception = assertThrows(
                UseCaseException.class,
                () -> service.createProduct(productRequest(999999L))
        );
        assertEquals(UseCaseException.Kind.INVALID_INPUT, exception.kind());
        verify(products, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void createBatch_savesBatchAndCalculatesTotals() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(warehouse.getId()).thenReturn(1L);
        when(batches.saveAndFlush(any(Batch.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.createBatch(batchRequest("BATCH-001", LocalDate.of(2027, 5, 19)));

        ArgumentCaptor<Batch> captor = ArgumentCaptor.forClass(Batch.class);
        verify(batches).saveAndFlush(captor.capture());
        Batch saved = captor.getValue();
        assertEquals(100, saved.getQuantity());
        assertEquals(0, new BigDecimal("300.000").compareTo(saved.getVolumeDm3()));
        assertEquals(0, new BigDecimal("150.000").compareTo(saved.getWeightKg()));
        assertEquals("AWAITING_PUTAWAY", saved.getStatus().name());
    }

    @Test
    void createBatch_rejectsExpiryDateOnReceivingDate() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));

        UseCaseException exception = assertThrows(
                UseCaseException.class,
                () -> service.createBatch(batchRequest("BATCH-002", LocalDate.of(2026, 11, 20)))
        );
        assertEquals(UseCaseException.Kind.INVALID_INPUT, exception.kind());
        verify(batches, never()).saveAndFlush(any(Batch.class));
    }

    private DataIntegrityViolationException uniqueViolation(String index) {
        var detail = new ServerErrorMessage("SERROR\0C23505\0Mduplicate\0tbatches\0n" + index + "\0\0");
        return new DataIntegrityViolationException("flush", new PSQLException(detail));
    }

    @Test
    void createBatch_mapsConcurrentCodeCollisionToConflict() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(batches.saveAndFlush(any(Batch.class)))
                .thenThrow(uniqueViolation("batches_warehouse_id_batch_code_idx"));
        var error = assertThrows(UseCaseException.class, () -> service.createBatch(batchRequest("RACE", null)));
        assertEquals(UseCaseException.Kind.CONFLICT, error.kind());
        assertEquals("Batch code already exists in warehouse", error.getMessage());
    }

    @Test
    void createBatch_doesNotMisreportOtherUniqueViolations() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        var failure = uniqueViolation("uq_batches_arrival_seq");
        when(batches.saveAndFlush(any(Batch.class))).thenThrow(failure);
        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> service.createBatch(batchRequest("OTHER", null))));
    }

    @Test
    void createBatch_rejectsDuplicateBatchCode() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(warehouse.getId()).thenReturn(1L);
        when(batches.existsByWarehouseIdAndBatchCode(1L, "BATCH-001"))
                .thenReturn(true);

        UseCaseException exception = assertThrows(
                UseCaseException.class,
                () -> service.createBatch(batchRequest("BATCH-001", LocalDate.of(2027, 5, 19)))
        );
        assertEquals(UseCaseException.Kind.CONFLICT, exception.kind());
        verify(batches, never()).saveAndFlush(any(Batch.class));
    }

    @Test
    void updateRecalculatesProductVolumeAndPreservesExistingBatchTotals() {
        when(warehouse.getId()).thenReturn(1L);
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        var existingBatch = new Batch(product, "EXISTING", 10, LocalDate.of(2026, 12, 1), null);

        var updated = service.updateProduct(1L, updateRequest(300, null));

        assertEquals("EDITED-001", updated.sku());
        assertEquals("Updated product", updated.name());
        assertEquals(0, new BigDecimal("4.5").compareTo(updated.unitVolumeDm3()));
        assertEquals(0, new BigDecimal("2.5").compareTo(updated.unitWeightKg()));
        assertEquals(0, new BigDecimal("30").compareTo(existingBatch.getVolumeDm3()));
        assertEquals(0, new BigDecimal("15").compareTo(existingBatch.getWeightKg()));
        verify(products).flush();
    }

    @Test
    void updateRejectsGroupOutsideWarehouse() {
        when(warehouse.getId()).thenReturn(1L);
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));

        var error = assertThrows(UseCaseException.class, () -> service.updateProduct(1L, updateRequest(300, 99L)));

        assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
        assertEquals("DEMO-001", product.getSku());
        verify(products, never()).flush();
    }

    @Test
    void archiveIsIdempotentAndBlocksUpdatesAndNewBatches() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));

        assertTrue(service.archiveProduct(1L).archived());
        assertTrue(service.archiveProduct(1L).archived());
        assertEquals(UseCaseException.Kind.CONFLICT,
                assertThrows(UseCaseException.class, () -> service.updateProduct(1L, updateRequest(300, null))).kind());
        assertEquals(UseCaseException.Kind.INVALID_INPUT,
                assertThrows(UseCaseException.class, () -> service.createBatch(batchRequest("NEW", null))).kind());
        verifyNoInteractions(batches);
        verify(products, never()).delete(any(Product.class));
    }

    @Test
    void updateMapsDuplicateSkuToConflict() {
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        doThrow(new DataIntegrityViolationException("duplicate",
                new java.sql.SQLException("unique warehouse and SKU", "23505"))).when(products).flush();

        var error = assertThrows(UseCaseException.class, () -> service.updateProduct(1L, updateRequest(300, null)));

        assertEquals(UseCaseException.Kind.CONFLICT, error.kind());
    }

    @Test
    void archiveReturnsNotFoundForUnknownProduct() {
        assertEquals(UseCaseException.Kind.NOT_FOUND,
                assertThrows(UseCaseException.class, () -> service.archiveProduct(999L)).kind());
    }

    @Test
    void updateBatchKeepsIdentityAndRecalculatesTotals() {
        var batch = awaitingBatch();
        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));

        var updated = service.updateBatch(9L, editRequest("  NEW-CODE  ", LocalDate.of(2027, 1, 1)));

        assertEquals(9L, updated.id());
        assertEquals("NEW-CODE", updated.batchCode());
        assertEquals(20, updated.quantity());
        assertEquals(0, new BigDecimal("60").compareTo(updated.volumeDm3()));
        assertEquals(0, new BigDecimal("30").compareTo(updated.weightKg()));
        assertEquals("AWAITING_PUTAWAY", batch.getStatus().name());
        verify(batches).flush();
    }

    @Test
    void updateBatchRejectsExpiredOnReceivingDateAndDuplicateCode() {
        var batch = awaitingBatch();
        assertEquals(UseCaseException.Kind.INVALID_INPUT, assertThrows(UseCaseException.class,
                () -> service.updateBatch(9L, editRequest("NEW", batch.getReceivingDate()))).kind());

        when(products.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(batches.existsByWarehouseIdAndBatchCodeAndIdNot(1L, "DUPLICATE", 9L)).thenReturn(true);
        assertEquals(UseCaseException.Kind.CONFLICT, assertThrows(UseCaseException.class,
                () -> service.updateBatch(9L, editRequest("DUPLICATE", null))).kind());
        assertEquals("ORIGINAL", batch.getBatchCode());
        verify(batches, never()).flush();
    }

    @Test
    void updateBatchReportsMissingBatch() {
        assertEquals(UseCaseException.Kind.NOT_FOUND, assertThrows(UseCaseException.class,
                () -> service.updateBatch(9L, editRequest("NEW", null))).kind());
        verifyNoInteractions(products);
    }

    @Test
    void updateBatchRejectsSimulationWarehouse() {
        var batch = new Batch(product, "ORIGINAL", 10, LocalDate.of(2026, 12, 1), null);
        when(batches.findByIdForUpdate(9L)).thenReturn(Optional.of(batch));
        when(warehouse.getKind()).thenReturn(WarehouseKind.SIMULATION);
        assertEquals(UseCaseException.Kind.INVALID_INPUT, assertThrows(UseCaseException.class,
                () -> service.updateBatch(9L, editRequest("NEW", null))).kind());
        verifyNoInteractions(products);
    }

    private Batch awaitingBatch() {
        var batch = new Batch(product, "ORIGINAL", 10, LocalDate.of(2026, 12, 1), null);
        org.springframework.test.util.ReflectionTestUtils.setField(batch, "id", 9L);
        when(batches.findByIdForUpdate(9L)).thenReturn(Optional.of(batch));
        when(warehouse.getKind()).thenReturn(WarehouseKind.LIVE);
        when(warehouse.getId()).thenReturn(1L);
        return batch;
    }

    private UpdateBatchRequest editRequest(String code, LocalDate expiry) {
        return new UpdateBatchRequest(1L, code, 20, LocalDate.of(2026, 12, 1), expiry);
    }

    private UpdateProductRequest updateRequest(int length, Long groupId) {
        return new UpdateProductRequest("EDITED-001", "Updated product", length, 150, 100,
                new BigDecimal("2.5"), groupId, null, OutboundFlow.PICKING);
    }
}
