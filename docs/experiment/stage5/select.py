import csv
import json
import statistics
import sys
from pathlib import Path

def tune(path):
    with open(path, newline='', encoding='utf-8') as file:
        rows = list(csv.DictReader(file))
    types = ['S1', 'S2', 'S3']
    baselines = ['nearest_feasible', 'pick_frequency']
    candidates = [f'W{i}' for i in range(8)]
    assert len(rows) == 150
    groups = {(t, s): [r for r in rows if r['type'] == t and r['strategy'] == s]
              for t in types for s in baselines+candidates}
    for t in types:
        for i in range(5):
            seed = 1 + types.index(t)*5+i
            paired = [r for r in rows if int(r['seed']) == seed]
            assert {r['type'] for r in paired} == {t}
            assert {r['strategy'] for r in paired} == set(baselines+candidates)
            assert len({r['hash'] for r in paired}) == 1
    def mean(t, s, m):
        values = [r[m] for r in groups[t, s]]
        assert len(values) == 5
        return None if 'null' in values else statistics.mean(map(float, values))
    def valid(s):
        return all(float(r['kpi4']) == 0 for t in types for r in groups[t, s])
    def overall(s,m):
        values = [mean(t,s,m) for t in types]
        return None if None in values else statistics.mean(values)
    assert all(valid(s) for s in baselines)
    scores = []
    for s in candidates:
        failures = []
        if not valid(s):
            failures.append('KPI4')
        for t in types:
            for b in baselines:
                if mean(t,s,'rejected') > mean(t,b,'rejected') + 1e-9:
                    failures.append(f'{t} rejected vs {b}')
                if t == 'S2' and mean(t,s,'kpi3') < mean(t,b,'kpi3') - 1e-9:
                    failures.append(f'{t} KPI3 vs {b}')
        distance, moves = overall(s,'kpi1'), overall(s,'kpi2')
        loss = None if distance is None or moves is None else (
            .5 * distance / max(overall(baselines[0],'kpi1'),1)
            + .5 * moves / max(overall(baselines[0],'kpi2'),1))
        if loss is None:
            failures.append('missing primary metric')
        scores.append(dict(candidate=s, loss=loss, failures=failures,
                           s2_kpi3=mean('S2',s,'kpi3'), s3_si1=mean('S3',s,'si1')))
    eligible = [r for r in scores if not r['failures']]
    if not eligible:
        assert valid('W0')
    selected = min(eligible, key=lambda x:(x['loss'],-x['s2_kpi3'],
                   -(x['s3_si1'] if x['s3_si1'] is not None else -1),x['candidate'])) if eligible else scores[0]
    return dict(selected=selected['candidate'], fallback=not eligible, candidates=scores)

if __name__ == '__main__':
    print(json.dumps(tune(Path(sys.argv[1])), indent=2))
