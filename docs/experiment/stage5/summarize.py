import csv
import statistics
import sys

with open(sys.argv[1], newline='', encoding='utf-8') as file:
    rows = list(csv.DictReader(file))
strategies = ['nearest_feasible', 'pick_frequency', 'weighted_score']
types = ['S1', 'S2', 'S3']
metrics = ['kpi1', 'kpi2', 'kpi3', 'kpi4', 'si1', 'si2', 'accepted', 'rejected',
           'rejected_volume', 'short_life_count', 'runtime_ms']
assert len(rows) == 90
writer = csv.writer(sys.stdout, lineterminator='\n')
writer.writerow(['type','metric'] + [f'{s}_{field}' for s in strategies for field in ('mean','sample_sd','n')]
                + ['delta_vs_b1','delta_vs_b2'])
for i,t in enumerate(types):
    data = [r for r in rows if r['type'] == t]
    for seed in range(101 + 10*i, 111 + 10*i):
        pair = [r for r in data if int(r['seed']) == seed]
        assert len(pair) == 3 and {r['strategy'] for r in pair} == set(strategies)
        assert len({r['hash'] for r in pair}) == 1
        assert all(int(r['accepted'])+int(r['rejected']) == 1000 for r in pair)
    for m in metrics:
        stats = []
        for s in strategies:
            v = [float(r[m]) for r in data if r['strategy'] == s and r[m] != 'null']
            stats.append((statistics.mean(v) if v else None,
                          statistics.stdev(v) if len(v)>1 else None,len(v)))
        a = stats[-1][0]
        writer.writerow([t,m,*(x for group in stats for x in group),
                         *(None if a is None or b[0] is None else a-b[0] for b in stats[:2])])
