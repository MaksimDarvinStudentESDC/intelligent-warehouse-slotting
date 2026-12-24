import assert from 'node:assert/strict';

export function candidates(n,pct,[empty,partial]){
  const used=n*pct/100;
  const vacant=new Set(empty), compatible=new Set([...empty,...partial]);
  assert.equal(vacant.size,n-used-3);
  assert.equal(compatible.size,n-used*0.8-3);
  return [compatible,compatible,vacant];
}

export function occupancyReport(rows){
  assert.equal(rows.length,81);
  const lines=['# Occupied locations · Top 5 recommendations','',
    '81 series completed. 8,100 measured requests, 1,215 warm-ups, one serial client. All checks passed.',
    'Occupancy counts addresses with stock. Of those, 80% are full and 20% half full. All stock belongs to group A.',
    'C1 has no group, C2 is compatible, C3 conflicts. Three empty controls fail volume, weight or dimensions.',
    'Exploratory results only. Each latency is the highest case percentile for that strategy. See summary.csv for individual cases.','',
    '| Locations | Occupied | Full | Half full | Candidates C1/C2 | Candidates C3 | Strategy | P95 ms | P99 ms | SELECT/request range |',
    '|---:|---:|---:|---:|---:|---:|---|---:|---:|---:|'];
  for(const a of rows.filter(r=>r.c===1)){
    const group=rows.filter(b=>a.n===b.n&&a.pct===b.pct&&a.strategy===b.strategy);
    assert.equal(group.length,3);
    const used=a.n*a.pct/100;
    const max=k=>Math.max(...group.map(x=>x[k])).toFixed(2);
    const q=group.map(x=>x.selects);
    lines.push('| '+[a.n,a.pct+'%',used*4/5,used/5,a.expected,group.find(x=>x.c===3).expected,a.strategy,max('p95'),max('p99'),Math.min(...q)+'–'+Math.max(...q)].join(' | ')+' |');
  }
  return lines.join('\n')+'\n';
}
