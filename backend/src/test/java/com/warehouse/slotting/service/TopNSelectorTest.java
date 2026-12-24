package com.warehouse.slotting.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TopNSelectorTest {
    private record Candidate(int id, int priority) {}

    @Test
    void matchesStableFullSortForSeededDataAndDifferentLimits() {
        var order = Comparator.comparingInt(Candidate::priority);
        for (int seed = 0; seed < 12; seed++) {
            var random = new Random(seed);
            var candidates = IntStream.range(0, 257)
                    .mapToObj(i -> new Candidate(i, random.nextInt(13))).toList();
            for (int k : List.of(1, 2, 5, 17, 100, 257, 300)) {
                assertEquals(candidates.stream().sorted(order).limit(k).toList(),
                        TopNSelector.select(candidates, k, order), "seed=" + seed + ", k=" + k);
                assertEquals(candidates.stream().sorted(order.reversed()).limit(k).toList(),
                        TopNSelector.select(candidates, k, order.reversed()), "reverse order");
            }
        }
    }

    @Test
    void equalPriorityAtCutoffKeepsEarlierCandidate() {
        var order = Comparator.comparingInt(Candidate::priority);
        var first = new Candidate(1, 8);
        var second = new Candidate(2, 8);
        var best = new Candidate(3, 1);
        var laterEqual = new Candidate(4, 8);
        assertEquals(List.of(best, first),
                TopNSelector.select(List.of(first, second, best, laterEqual), 2, order));
        assertEquals(List.of(first, second),
                TopNSelector.select(List.of(first, second, laterEqual), 2, order));
    }

    @Test
    void supportsEmptySingletonAndLimitGreaterThanInput() {
        assertEquals(List.of(), TopNSelector.select(List.<Integer>of(), 5, Comparator.naturalOrder()));
        assertEquals(List.of(7), TopNSelector.select(List.of(7), 1, Comparator.naturalOrder()));
        assertEquals(List.of(1, 2, 3),
                TopNSelector.select(List.of(3, 1, 2), Integer.MAX_VALUE, Comparator.naturalOrder()));
    }

    @Test
    void nonPositiveLimitsReturnEmptyWithoutMapping() {
        AtomicInteger mapped = new AtomicInteger();
        for (int k : List.of(0, -1)) {
            assertEquals(List.of(), TopNSelector.selectMapped(List.of(1, 2), k, i -> {
                mapped.incrementAndGet();
                return i;
            }, Comparator.<Integer>naturalOrder()));
        }
        assertEquals(0, mapped.get());
    }

    @Test
    void mapsEveryCandidateOnceIncludingNonWinners() {
        var input = IntStream.range(0, 500).boxed().toList();
        AtomicInteger mapped = new AtomicInteger();
        var result = TopNSelector.selectMapped(input, 5, i -> {
            mapped.incrementAndGet();
            return new Candidate(i, -i);
        }, Comparator.comparingInt(Candidate::priority));
        assertEquals(500, mapped.get());
        assertEquals(List.of(499, 498, 497, 496, 495), result.stream().map(Candidate::id).toList());
        // Bad data outside the final Top-N must not be silently ignored.
        assertThrows(IllegalArgumentException.class, () -> TopNSelector.selectMapped(
                List.of(1, 2, 3), 1, i -> {
                    if (i == 3) throw new IllegalArgumentException("Invalid candidate");
                    return i;
                }, Comparator.<Integer>naturalOrder()));
    }

    @Test
    void doesNotMutateInputOrExposeMutableResult() {
        var candidates = new ArrayList<>(List.of(4, 3, 1, 2));
        var result = TopNSelector.select(candidates, 2, Comparator.naturalOrder());
        assertEquals(List.of(4, 3, 1, 2), candidates);
        assertEquals(List.of(1, 2), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(5));
    }

    @Test
    void fixedTopFiveHasLinearComparisonBoundOnShuffledInputs() {
        // Count deterministic comparator calls, not elapsed time/JIT-dependent timings.
        for (int n : List.of(1_000, 5_000, 10_000, 20_000)) {
            var candidates = new ArrayList<>(IntStream.range(0, n).boxed().toList());
            Collections.shuffle(candidates, new Random(217));
            AtomicInteger comparisons = new AtomicInteger();
            Comparator<Integer> counting = (a, b) -> {
                comparisons.incrementAndGet();
                return Integer.compare(a, b);
            };
            assertEquals(List.of(0, 1, 2, 3, 4), TopNSelector.select(candidates, 5, counting));
            assertTrue(comparisons.get() <= 3 * n,
                    () -> "Unexpected comparison count for n=" + n + ": " + comparisons.get());
        }
    }

    @Test
    void descendingInputAlsoHasLinearComparisonBoundForFixedLimit() {
        int n = 10_000;
        var candidates = IntStream.iterate(n, i -> i - 1).limit(n).boxed().toList();
        AtomicInteger comparisons = new AtomicInteger();
        Comparator<Integer> counting = (a, b) -> {
            comparisons.incrementAndGet();
            return Integer.compare(a, b);
        };
        assertEquals(List.of(1, 2, 3, 4, 5), TopNSelector.select(candidates, 5, counting));
        assertTrue(comparisons.get() <= 10 * n, () -> "Comparisons: " + comparisons.get());
    }
}
