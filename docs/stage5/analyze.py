"""Reproduce the paired validation table and tuning Pareto plots."""
import argparse
import csv
import itertools
from collections import defaultdict
from pathlib import Path
from statistics import mean, stdev
from math import isclose, isfinite, sqrt

from scipy.stats import rankdata, t
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

TYPES = ("S1", "S2", "S3")
BASELINES = {"nearest_feasible": "B1", "pick_frequency": "B2"}
CANDIDATES = tuple(f"W{i}" for i in range(8))
METRICS = {"kpi1": -1, "kpi2": -1, "si1": 1}


def groups(path, strategies, first, count):
    paired = defaultdict(dict)
    with path.open(newline="", encoding="utf-8-sig") as file:
        for row in csv.DictReader(file):
            key = row["type"], int(row["seed"])
            strategy = row["strategy"]
            if strategy in paired[key] or float(row["kpi4"]) != 0:
                raise ValueError(f"{path}: duplicate or invalid run {key}, {strategy}")
            paired[key][strategy] = row
    expected = {(name, seed) for i, name in enumerate(TYPES)
                for seed in range(first + i * count, first + (i + 1) * count)}
    if paired.keys() != expected:
        raise ValueError(f"{path}: unexpected seed set")
    for key, rows in paired.items():
        hashes = {row["hash"] for row in rows.values()}
        if set(rows) != set(strategies) or len(hashes) != 1 or "" in hashes:
            raise ValueError(f"{path}: incompatible pairs for {key}")
    return paired


def number(row, field):
    value = float(row[field])
    if not isfinite(value):
        raise ValueError(f"Non-finite {field}")
    return value


def signed_rank_p(deltas):
    nonzero = [x for x in deltas if x]
    if not nonzero:
        return 1.0
    ranks = rankdata([abs(x) for x in nonzero])
    observed = abs(sum(rank if delta > 0 else -rank for rank, delta in zip(ranks, nonzero)))
    extreme = sum(abs(sum(sign * rank for sign, rank in zip(signs, ranks))) >= observed
                  for signs in itertools.product((-1, 1), repeat=len(ranks)))
    return extreme / 2 ** len(ranks)


def validation(paired, metrics=METRICS):
    output = []
    for scenario in TYPES:
        runs = [rows for (name, _), rows in sorted(paired.items()) if name == scenario]
        for metric, direction in metrics.items():
            for strategy, baseline in BASELINES.items():
                deltas = [round(number(rows["weighted_score"], metric)
                                - number(rows[strategy], metric), 9) for rows in runs]
                n = len(deltas)
                average = mean(deltas)
                half_width = t.ppf(.975, n - 1) * stdev(deltas) / sqrt(n)
                row = dict(scenario=scenario, metric=metric.upper(), baseline=baseline,
                           n=n, delta=average, ci_low=average - half_width,
                           ci_high=average + half_width, wilcoxon_p=signed_rank_p(deltas),
                           wins=sum(direction * x > 0 for x in deltas),
                           ties=deltas.count(0), losses=sum(direction * x < 0 for x in deltas))
                output.append(row)
    previous = 0.0
    for index, row in enumerate(sorted(output, key=lambda x: x["wilcoxon_p"])):
        adjusted = min(1.0, row["wilcoxon_p"] * (len(output) - index))
        row["holm_p"] = max(adjusted, previous)
        previous = row["holm_p"]
    return output


def tuning(paired):
    points = []
    for scenario in TYPES:
        runs = [rows for (name, _), rows in sorted(paired.items()) if name == scenario]
        panel = []
        for strategy in (*BASELINES, *CANDIDATES):
            panel.append(dict(scenario=scenario, strategy=BASELINES.get(strategy, strategy),
                              kpi1=mean(number(rows[strategy], "kpi1") for rows in runs),
                              kpi2=mean(number(rows[strategy], "kpi2") for rows in runs),
                              si1=mean(number(rows[strategy], "si1") for rows in runs)))
        for row in panel:
            peers = panel if row["strategy"] in CANDIDATES else []
            row["pareto"] = row["strategy"] in CANDIDATES and not any(
                other["strategy"] in CANDIDATES
                and other["kpi2"] <= row["kpi2"] and other["si1"] >= row["si1"]
                and (other["kpi2"] < row["kpi2"] or other["si1"] > row["si1"])
                for other in peers)
            def dominates(other):
                scores = (other["kpi1"], other["kpi2"], -other["si1"])
                target = (row["kpi1"], row["kpi2"], -row["si1"])
                return all(a <= b for a, b in zip(scores, target)) and scores != target
            row["pareto_3d"] = row["strategy"] in CANDIDATES and not any(
                dominates(other) for other in panel if other["strategy"] in CANDIDATES)
        points.extend(panel)
    return points


def diagnostics(original, replayed):
    output = []
    for key, rows in original.items():
        for strategy, reference in rows.items():
            row = replayed[key][strategy]
            if reference["hash"] != row["hash"]:
                raise ValueError(f"Dataset hash differs for {key}, {strategy}")
            for field in ("kpi1", "kpi2", "kpi3", "kpi4", "si1", "si2", "accepted",
                          "rejected", "rejected_volume", "short_life_count"):
                if not isclose(number(reference, field), number(row, field), rel_tol=0, abs_tol=1e-9):
                    raise ValueError(f"Replay differs for {key}, {strategy}, {field}")
    for scenario in TYPES:
        for strategy in (*BASELINES, "weighted_score"):
            rows = [runs[strategy] for (name, _), runs in replayed.items() if name == scenario]
            def average(field):
                return mean(number(row, field) for row in rows)
            def cohort_percentage(field):
                return mean(100 * number(row, field) / number(row, "short_life_count") for row in rows)
            output.append(dict(scenario=scenario, strategy=BASELINES.get(strategy, "W1"),
                               kpi2b=average("kpi2b"), kpi1b=average("kpi1b"),
                               kpi1b_final=average("kpi1b_final"),
                               relocation_distance_m=average("relocation_distance_m"),
                               capped_checkpoints=sum(number(row, "capped_checkpoints") for row in rows),
                               checkpoints=sum(number(row, "checkpoints") for row in rows),
                               short_life_original_fast_pct=cohort_percentage("short_life_initially_fast"),
                               short_life_final_fast_pct=cohort_percentage("short_life_finally_fast")))
    return output


def work_summary(replayed):
    output = []
    for scenario in TYPES:
        for strategy in (*BASELINES, "weighted_score"):
            rows = [runs[strategy] for (name, _), runs in replayed.items() if name == scenario]
            putaway = mean(number(row, "kpi1") * number(row, "accepted") for row in rows)
            relocations = mean(number(row, "relocation_distance_m") for row in rows)
            output.append(dict(scenario=scenario, strategy=BASELINES.get(strategy, "W1"),
                               putaway_proxy_m=putaway, relocation_distance_m=relocations,
                               combined_proxy_m=putaway + relocations,
                               kpi1b_final=mean(number(row, "kpi1b_final") for row in rows)))
    return output


def plot_regimes(replayed, path):
    from matplotlib.colors import ListedColormap
    import numpy as np

    rows = work_summary(replayed)
    picks = np.linspace(0, 3000, 301)
    price = np.linspace(0, 3, 151)
    x, y = np.meshgrid(picks, price)
    fig, axes = plt.subplots(1, 3, figsize=(12, 4), sharey=True, layout="constrained")
    for axis, scenario in zip(axes, TYPES):
        by_strategy = {row["strategy"]: row for row in rows if row["scenario"] == scenario}
        w1, b2 = by_strategy["W1"], by_strategy["B2"]
        delta = (w1["putaway_proxy_m"] - b2["putaway_proxy_m"]
                 + y * (w1["relocation_distance_m"] - b2["relocation_distance_m"])
                 + x * (w1["kpi1b_final"] - b2["kpi1b_final"]))
        axis.contourf(x, y, delta, levels=[delta.min() - 1, 0, delta.max() + 1],
                      cmap=ListedColormap(["#d1fae5", "#ffedd5"]))
        axis.contour(x, y, delta, levels=[0], colors=["#334155"], linewidths=1.5)
        axis.axhline(1, color="#64748b", linestyle=":", linewidth=1)
        axis.text(0.06, 0.87, "W1 lower", transform=axis.transAxes, fontsize=9)
        axis.text(0.69, 0.09, "B2 lower", transform=axis.transAxes, fontsize=9)
        axis.set(title=scenario, xlabel="Number of picks")
    axes[0].set_ylabel("Relative relocation cost per metre")
    fig.suptitle("Exploratory workload map · W1 vs B2")
    fig.savefig(path, dpi=180)
    plt.close(fig)


def plot(points, path, *, distance=False):
    fig, axes = plt.subplots(1, 3, figsize=(13, 4.5), sharey=True, layout="constrained")
    offsets = {
        "S1": {"W0": (5, -12)},
        "S2": {"W1": (-19, -13), "W0": (-15, 15), "W6": (5, 21),
               "W3": (8, 8), "W7": (10, -12)},
        "S3": {"W6": (-17, -14), "W0": (5, -12)},
    }
    for axis, scenario in zip(axes, TYPES):
        panel = [row for row in points if row["scenario"] == scenario]
        y = "kpi1" if distance else "si1"
        front = sorted((row["kpi2"], row["si1"]) for row in panel if row["pareto"])
        if front and not distance:
            axis.plot(*zip(*front), color="#059669", alpha=.55, linewidth=1.4)
        for row in panel:
            name = row["strategy"]
            on_front = row["pareto_3d" if distance else "pareto"]
            color = "#c2410c" if name == "W1" else "#059669" if on_front else "#475569"
            axis.scatter(row["kpi2"], row[y], color=color, marker="D" if name in BASELINES.values() else "o")
            if not distance or name in {"B1", "B2", "W1", "W2"}:
                axis.annotate(name, (row["kpi2"], row[y]),
                              xytext=(4, 4) if distance else offsets.get(scenario, {}).get(name, (4, 4)),
                              textcoords="offset points", fontsize=8)
        axis.set(title=scenario, xlabel="KPI2 · completed relocations")
        axis.margins(x=.13, y=.13)
        axis.grid(alpha=.22)
    axes[0].set_ylabel("KPI1 · putaway distance (m)" if distance else "SI1 · short-life stock in FAST (%)")
    front_name = "KPI1–KPI2–SI1 front" if distance else "KPI2–SI1 front"
    if distance:
        for axis in axes:
            axis.axvline(100, color="#64748b", linestyle=":", linewidth=1)
    fig.suptitle("Tuning scenarios · mean of five seeds per point\n"
                 f"Green = candidate {front_name}   |   Orange = W1   |   Diamonds = baselines")
    fig.savefig(path, dpi=180)
    plt.close(fig)


def write_csv(path, rows):
    with path.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage5", type=Path, help="directory with the original Stage 5 CSV files")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--diagnostics", type=Path, help="CSV emitted by Stage5Diagnostics")
    args = parser.parse_args()
    pairs = groups(args.stage5 / "validation.csv", (*BASELINES, "weighted_score"), 101, 10)
    tuning_pairs = groups(args.stage5 / "tuning.csv", (*BASELINES, *CANDIDATES), 1, 5)
    results, points = validation(pairs), tuning(tuning_pairs)
    args.out.mkdir(parents=True, exist_ok=True)
    write_csv(args.out / "paired-validation.csv", results)
    write_csv(args.out / "tuning-pareto.csv", points)
    plot(points, args.out / "tuning-pareto.png")
    plot(points, args.out / "tuning-kpi1.png", distance=True)
    if args.diagnostics:
        replayed = groups(args.diagnostics, (*BASELINES, "weighted_score"), 101, 10)
        write_csv(args.out / "diagnostics-summary.csv", diagnostics(pairs, replayed))
        write_csv(args.out / "work-summary.csv", work_summary(replayed))
        plot_regimes(replayed, args.out / "work-regime-map.png")
        write_csv(args.out / "paired-exploratory.csv", validation(replayed, {
            "kpi1b": -1, "kpi1b_final": -1, "kpi2b": -1, "relocation_distance_m": -1,
        }))


if __name__ == "__main__":
    main()
