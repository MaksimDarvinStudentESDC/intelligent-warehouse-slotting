package com.warehouse.slotting.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.Function;

/**
 * Stable best-first top-N selection without sorting the entire candidate set.
 * For f candidates and k = min(topN, f), selection takes O(f log(k + 1))
 * comparisons and O(k) auxiliary retained entries. Only the k winners are sorted.
 */
public final class TopNSelector {
    private TopNSelector() {
    }

    public static <T> List<T> select(
            Iterable<? extends T> candidates, int topN, Comparator<? super T> order) {
        return selectMapped(candidates, topN, Function.identity(), order);
    }

    /**
     * Maps each candidate exactly once for positive topN; rejected values are
     * not retained. The comparator must put the best value first.
     * Equal values preserve encounter order, matching a stable full sort.
     */
    public static <S, T> List<T> selectMapped(
            Iterable<? extends S> candidates, int topN,
            Function<? super S, ? extends T> mapper, Comparator<? super T> order) {
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(mapper, "mapper");
        Objects.requireNonNull(order, "order");
        if (topN <= 0) {
            return List.of();
        }

        Comparator<Indexed<T>> bestFirst = (left, right) -> {
            int compared = order.compare(left.value(), right.value());
            return compared != 0 ? compared : Long.compare(left.index(), right.index());
        };

        // A reversed comparator puts the worst currently retained value at the head.
        // Do not allocate an array of topN elements up front for a small input.
        PriorityQueue<Indexed<T>> winners =
                new PriorityQueue<>(Math.min(topN, 16), bestFirst.reversed());
        long index = 0;
        for (S candidate : candidates) {
            T value = Objects.requireNonNull(mapper.apply(candidate), "candidate");
            if (winners.size() < topN) {
                winners.add(new Indexed<>(value, index));
            } else if (order.compare(value, winners.element().value()) < 0) {
                winners.remove();
                winners.add(new Indexed<>(value, index));
            }
            // On an equal comparison the earlier retained entry wins.
            index++;
        }

        List<Indexed<T>> selected = new ArrayList<>(winners);
        selected.sort(bestFirst);
        return selected.stream().map(Indexed::value).toList();
    }

    private record Indexed<T>(T value, long index) {
    }
}
