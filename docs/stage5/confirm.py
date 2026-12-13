"""Apply the predeclared v1.3 selection rule and report fresh comparisons."""
import argparse
import json
from pathlib import Path
from statistics import mean, stdev
from math import sqrt

from analyze import CANDIDATES, TYPES, groups, number, t, write_csv


def metric(rows, strategy, field):
    return mean(number(run[strategy], field) for run in rows)


def by_type(paired, scenario):
    return [run for (kind, _), run in sorted(paired.items()) if kind == scenario]


def eligible(rows, candidate):
    return (
        all(number(run[candidate], "rejected") == 0 for run in rows)
        and metric(rows, candidate, "si1") >= metric(rows, "W1", "si1") - 1e-9
        and metric(rows, candidate, "relocation_distance_m")
        <= 1.25 * metric(rows, "W1", "relocation_distance_m") + 1e-9
    )


def selection(path):
    paired = groups(path, CANDIDATES, 1, 5)
    score = {}
    for candidate in CANDIDATES:
        rows = [by_type(paired, name) for name in TYPES]
        score[candidate] = dict(
            mean_kpi1b_final=mean(metric(group, candidate, "kpi1b_final") for group in rows),
            passes={name: eligible(group, candidate) for name, group in zip(TYPES, rows)},
        )
    good = [name for name, row in score.items() if all(row["passes"].values())]
    if "W1" not in good:
        raise ValueError("Reference W1 failed the tuning guardrails")
    best = min(good, key=lambda x: (score[x]["mean_kpi1b_final"], x))
    selected = best if score[best]["mean_kpi1b_final"] <= .995 * score["W1"]["mean_kpi1b_final"] else "W1"
    return dict(best=best, selected=selected, candidates=score)


def confirmation(path, selected, out):
    strategies = ("B1", "B2", "W1") if selected == "W1" else ("B1", "B2", "W1", selected)
    paired = groups(path, strategies, 201, 10)
    comparisons = [("W1", "B1"), ("W1", "B2")]
    if selected != "W1":
        comparisons.extend((selected, ref) for ref in strategies[:-1])
    output = []
    for scenario in TYPES:
        rows = by_type(paired, scenario)
        for candidate, reference in comparisons:
            for field, direction in (("kpi1b_final", -1), ("si1", 1), ("relocation_distance_m", -1)):
                values = [number(row[candidate], field) - number(row[reference], field) for row in rows]
                delta = mean(values)
                width = t.ppf(.975, len(values) - 1) * stdev(values) / sqrt(len(values))
                output.append(dict(scenario=scenario, metric=field, candidate=candidate, reference=reference,
                                   delta=delta, ci_low=delta-width, ci_high=delta+width,
                                   wins=sum(direction*x > 1e-9 for x in values),
                                   ties=sum(abs(x) <= 1e-9 for x in values)))
    write_csv(out / "v13-paired.csv", output)
    data = list(paired.values())
    summary = dict(selected=selected,
                   b2_lower_than_w1={name: metric(by_type(paired, name), "B2", "kpi1b_final")
                                    < metric(by_type(paired, name), "W1", "kpi1b_final") for name in TYPES})
    if selected != "W1":
        summary["passes"] = {name: eligible(by_type(paired, name), selected) for name in TYPES}
        summary["meets_kpi1b_final_target"] = metric(data, selected, "kpi1b_final") <= .995 * metric(data, "W1", "kpi1b_final")
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--confirm", action="store_true")
    args = parser.parse_args()
    selected = selection(args.out / "v13-tuning.csv")
    if args.confirm:
        decisions = confirmation(args.out / "v13-validation.csv", selected["selected"], args.out)
        (args.out / "v13-confirmation.json").write_text(json.dumps(decisions, indent=2) + "\n")
    else:
        (args.out / "v13-selection.json").write_text(json.dumps(selected, indent=2) + "\n")
        print(selected["selected"])


if __name__ == "__main__":
    main()
