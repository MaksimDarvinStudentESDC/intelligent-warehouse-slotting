package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import com.warehouse.slotting.exception.UseCaseException;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConstraintViolationServiceTest {
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-01T10:00:00Z");
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final ConstraintViolationService service = new ConstraintViolationService(db);

    @Test
    void recordsDistinctViolationsWithTheirCategoriesAndHistoricalCodes() {
        var batch = mock(Batch.class);
        when(batch.getId()).thenReturn(2L);
        when(batch.getBatchCode()).thenReturn("BATCH-2");
        var location = mock(Location.class);
        when(location.getId()).thenReturn(3L);
        when(location.getCode()).thenReturn("ST-03");
        var reasons = List.of("INSUFFICIENT_VOLUME", "DIMENSIONS_EXCEEDED", "INCOMPATIBLE_PRODUCTS",
                "LOCATION_INACTIVE", "BATCH_EXPIRED", "UNKNOWN", "INSUFFICIENT_VOLUME");
        List<Object[]> rows = new ArrayList<>();
        when(db.batchUpdate(anyString(), ArgumentMatchers.<List<Object[]>>any())).thenAnswer(invocation -> {
            rows.addAll(invocation.getArgument(1));
            return new int[rows.size()];
        });

        service.record(1L, batch, location, NOW, reasons);

        assertEquals(6, rows.size());
        var categories = List.of("CAPACITY", "DIMENSIONS", "COMPATIBILITY", "LOCATION", "SHELF_LIFE", "OTHER");
        for (int index = 0; index < categories.size(); index++) {
            assertArrayEquals(new Object[]{1L, 2L, "BATCH-2", 3L, "ST-03",
                    categories.get(index), reasons.get(index), NOW}, rows.get(index));
        }
    }

    @Test
    void appliesFiltersMapsRowsAndPaginatesWithLookahead() throws Exception {
        var from = NOW.minusDays(1);
        var until = NOW.plusDays(1);
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(13L);
        when(rs.getLong("batch_id")).thenReturn(2L);
        when(rs.getLong("location_id")).thenReturn(3L);
        when(rs.getString("batch_code")).thenReturn("BATCH-2");
        when(rs.getString("location_code")).thenReturn("ST-03");
        when(rs.getString("category")).thenReturn("CAPACITY");
        when(rs.getString("reason")).thenReturn("INSUFFICIENT_VOLUME");
        when(rs.getObject("occurred_at", OffsetDateTime.class)).thenReturn(NOW);
        when(db.query(contains("occurred_at >= ? AND occurred_at < ? AND category = ?"),
                ArgumentMatchers.<RowMapper<ConstraintViolationService.Entry>>any(),
                eq(1L), eq(from), eq(until), eq("CAPACITY"), eq(26), eq(25L))).thenAnswer(invocation -> {
            RowMapper<ConstraintViolationService.Entry> mapper = invocation.getArgument(1);
            return java.util.Collections.nCopies(26, mapper.mapRow(rs, 0));
        });

        var report = service.report(1L, from, until, ConstraintViolationService.Category.CAPACITY, 1);
        assertTrue(report.hasNext());
        assertEquals(25, report.content().size());
        assertEquals(new ConstraintViolationService.Entry(13L, 2L, "BATCH-2", 3L, "ST-03",
                ConstraintViolationService.Category.CAPACITY, "INSUFFICIENT_VOLUME", NOW), report.content().getFirst());
    }

    @Test
    void rejectsInvalidFiltersWithoutQueryingDatabase() {
        assertThrows(UseCaseException.class, () -> service.report(0L, null, null, null, 0));
        assertThrows(UseCaseException.class, () -> service.report(1L, null, null, null, -1));
        assertThrows(UseCaseException.class, () -> service.report(1L, NOW, NOW, null, 0));
        verifyNoInteractions(db);
    }
}
