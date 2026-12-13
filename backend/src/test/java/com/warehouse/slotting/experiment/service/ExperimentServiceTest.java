package com.warehouse.slotting.experiment.service;

import com.warehouse.slotting.experiment.dto.ExperimentDto.Request;
import com.warehouse.slotting.experiment.model.ExperimentConfig;
import com.warehouse.slotting.experiment.model.ScenarioDefinition.Purpose;
import com.warehouse.slotting.experiment.model.ScenarioDefinition.Scale;
import com.warehouse.slotting.experiment.repository.ExperimentRepository;
import com.warehouse.slotting.experiment.repository.ScenarioRepository;
import com.warehouse.slotting.experiment.repository.ScenarioRepository.Stored;
import com.warehouse.slotting.experiment.repository.SimulationRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExperimentServiceTest {
    private final ExperimentRepository experiments = mock(ExperimentRepository.class);
    private final ScenarioRepository scenarios = mock(ScenarioRepository.class);
    private final SimulationRepository runs = mock(SimulationRepository.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final ExperimentExecutionService worker = mock(ExperimentExecutionService.class);
    private final ExperimentService service = new ExperimentService(experiments, scenarios, runs, transaction, worker);

    @BeforeEach
    void executeTransactionCallback() {
        lenient().when(transaction.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(new SimpleTransactionStatus());
        });
    }

    @ParameterizedTest
    @EnumSource(value = Purpose.class, names = {"TUNING", "VALIDATION"})
    void queuesEveryScenarioAndLocksOnlyValidation(Purpose purpose) {
        var request = new Request("Defense experiment", Scale.MICRO, purpose, LocalDate.of(2026, 11, 1), "v1");
        var stored = new Stored(12, 14, Map.of(), Map.of());
        when(experiments.create(eq(request.name()), any(ExperimentConfig.class), contains("Defense experiment")))
                .thenReturn(7L);
        when(scenarios.save(eq(7L), any(), contains("\"hash\""), anyString())).thenReturn(stored);
        when(runs.queue(stored, "v1")).thenReturn(20L);

        assertEquals(7L, service.create(request));

        int expectedRuns = purpose == Purpose.VALIDATION ? 30 : 15;
        verify(scenarios, times(expectedRuns)).save(eq(7L), any(), contains("\"hash\""), anyString());
        verify(runs, times(expectedRuns)).queue(stored, "v1");
        verify(experiments, times(purpose == Purpose.VALIDATION ? 1 : 0)).lock(7L);
        verify(worker).submit(eq(7L), argThat(jobs -> jobs.size() == expectedRuns
                && jobs.stream().allMatch(job -> job.run() == 20L && job.stored().equals(stored))), any());
    }

    @Test
    void rejectsUnsupportedRequestsBeforeAnyWrites() {
        var testRequest = new Request("Test", Scale.MICRO, Purpose.TEST, LocalDate.of(2026, 11, 1), "v1");

        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.create(null)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.create(testRequest))
                .getStatusCode().value());
        verifyNoInteractions(experiments, scenarios, runs, worker);
    }

    @Test
    void returnsExperimentStatusAndResults() {
        Map<String, Object> experiment = Map.of("id", 7L);
        List<Map<String, Object>> status = List.of(Map.of("status", "queued"));
        when(experiments.list()).thenReturn(List.of(experiment));
        when(experiments.get(7L)).thenReturn(experiment);
        when(runs.status(7L)).thenReturn(status);
        when(runs.results(7L)).thenReturn(List.of());

        assertEquals(List.of(experiment), service.list());
        assertEquals(Map.of("experiment", experiment, "runs", status), service.status(7L));
        assertEquals(List.of(), service.results(7L));
        assertNotNull(service.comparison(7L));
    }
}
