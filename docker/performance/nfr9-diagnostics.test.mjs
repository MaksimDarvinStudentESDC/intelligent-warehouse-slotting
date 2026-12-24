import test from 'node:test';
import assert from 'node:assert/strict';
import { orderedSizes, deltaStats, growthRows, extractPlanEntries } from './nfr9-diagnostics.mjs';

test('size order is predetermined and does not mutate the input',()=>{
  const sizes=[1000,5000,10000];
  assert.deepEqual(orderedSizes(sizes,'Ascending'),[1000,5000,10000]);
  assert.deepEqual(orderedSizes(sizes,'Descending'),[10000,5000,1000]);
  assert.deepEqual(orderedSizes(sizes,'Mixed'),[5000,10000,1000]);
  assert.deepEqual(sizes,[1000,5000,10000]);
  assert.deepEqual(orderedSizes([50,1000],'Descending'),[1000,50]);
});
const stat=(queryid,calls,exec=20)=>({queryid,toplevel:true,query:'select * from locations',
  calls,rows:calls*3,total_exec_time:exec,shared_blks_hit:calls*4,shared_blks_read:0,temp_blks_read:0,temp_blks_written:0});
test('query deltas retain only statements actually executed during the series',()=>{
  const d=deltaStats([stat('1',3),stat('2',5)], [stat('1',10,35),stat('2',5),stat('3',1,5)]);
  assert.equal(d.length,2);
  assert.equal(d[0].calls,7);assert.equal(d[0].total_exec_time,15);assert.equal(d[0].rows,21);
  assert.equal(d[1].calls,1);
});
test('counter reset or eviction is not interpreted as successful telemetry',()=>{
  assert.throws(()=>deltaStats([stat('1',4)],[stat('1',3)]),/Invalid SQL counters/);
  assert.throws(()=>deltaStats([stat('1',4)],[]),/disappeared/);
});
test('descending execution order still compares ascending sizes for matching groups',()=>{
  const r=(n,expected,p95,selects=5,pct=80,c=3,strategy='weighted_score')=>({n,expected,p95,selects,pct,c,strategy});
  const result=growthRows([r(10000,1997,180),r(1000,197,50),r(5000,997,100),r(1000,797,20,5,50),r(5000,3997,130,5,50)]);
  assert.equal(result.length,3);
  assert.deepEqual(result.map(x=>[x.n1,x.n2]),[[1000,5000],[5000,10000],[1000,5000]]);
  assert.ok(result[1].ratio_active<1);
  assert.equal(result[2].result,'REVIEW');
  assert.equal(growthRows([r(1000,197,10),r(5000,997,20,6)])[0].result,'REVIEW');
});
test('only application plan entries between exact capture markers are returned',()=>{
  const prefix='2026-12-22 12:00:00.001 UTC [99] ';
  const log=[
    prefix+'warehouse_app@warehouse_slotting_nfr LOG: duration: 0.1 ms plan:',
    '\tQuery Text: select ignored_before',
    prefix+'warehouse_admin@warehouse_slotting_nfr LOG:  NFR9_C1_BEGIN',
    prefix+'warehouse_app@warehouse_slotting_nfr LOG:  duration: 1.2 ms plan:',
    '\tQuery Text: select * from locations',
    '\tSeq Scan on locations  (actual rows=50 loops=1)',
    '\t  Buffers: shared hit=2',
    prefix+'warehouse_admin@warehouse_slotting_nfr LOG:  duration: 0.1 ms plan:',
    '\tQuery Text: admin query',
    prefix+'warehouse_admin@warehouse_slotting_nfr LOG:  NFR9_C1_END',
    prefix+'warehouse_app@warehouse_slotting_nfr LOG: duration: 0.1 ms plan:',
    '\tQuery Text: select ignored_after'
  ].join('\n');
  const matches=extractPlanEntries(log,'NFR9_C1_BEGIN','NFR9_C1_END');
  assert.equal(matches.length,1);assert.match(matches[0],/Seq Scan on locations/);
  assert.doesNotMatch(matches[0],/admin query|ignored_/);
  assert.throws(()=>extractPlanEntries(log,'BAD_BEGIN','BAD_END'),/markers missing/);
});
