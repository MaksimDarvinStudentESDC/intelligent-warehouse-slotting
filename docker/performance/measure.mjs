import { candidates, occupancyReport } from './occupancy.mjs';
import { createDiagnostics, orderedSizes } from './nfr9-diagnostics.mjs';
import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import os from 'node:os';
import { execFileSync } from 'node:child_process';
import assert from 'node:assert/strict';

const cfg = JSON.parse(Buffer.from(fs.readFileSync(0,'utf8').trim(),'base64').toString());
assert.match(cfg.project,/^warehouse-nfr-perf-[0-9a-f]{12}$/);
assert.match(cfg.url,/^http:\/\/127\.0\.0\.1:\d+$/);
const smoke=cfg.mode==='smoke', warm=smoke?1:15, count=smoke?3:100;
const extended=cfg.mode==='extended';
const occupancy=cfg.mode==='occupancy';
let pct=0;
const standardSizes=smoke?[50,1000]:(extended||occupancy)?[1000,5000,10000]:[50,100,200,500,1000];
const sizes=cfg.nfr9?orderedSizes(standardSizes,cfg.order):standardSizes;
const strategies=['nearest_feasible','pick_frequency','weighted_score'];
const file=name=>path.join(cfg.directory,name);
const save=(name,data)=>fs.writeFileSync(file(name),data);
const add=(name,values)=>fs.appendFileSync(file(name),(occupancy?[...values,pct]:values).join(',')+'\n');
const source=name=>fs.readFileSync(new URL(name,import.meta.url),'utf8');
function sql(input) {
  return execFileSync(cfg.docker,['--host',cfg.endpoint,'exec','-i',cfg.project+'-db',
    'psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','warehouse_admin','-d','warehouse_slotting_nfr'],
    {input,encoding:'utf8',timeout:60000}).trim();
}
const diagnostic=cfg.nfr9?createDiagnostics(cfg,sql,file):null;
const agent=new http.Agent({keepAlive:true,maxSockets:1});
async function request(route,token) {
  return new Promise((resolve,reject)=>{
    const start=performance.now();
    const req=http.request(cfg.url+route,{agent,method:token?'GET':'POST',
      headers:token?{Authorization:'Bearer '+token}:{'Content-Type':'application/json'}},res=>{
      const chunks=[];
      res.on('data',x=>chunks.push(x));
      res.on('error',reject);
      res.on('end',()=>resolve({ms:performance.now()-start,status:res.statusCode,body:Buffer.concat(chunks).toString()}));
    });
    req.on('error',reject);
    req.setTimeout(15000,()=>req.destroy(new Error('timeout')));
    req.end(token?undefined:JSON.stringify({login:cfg.login,password:cfg.password}));
  });
}
function validate(r,id,strategy,expected,allowed) {
  assert.equal(r.status,200);
  const x=JSON.parse(r.body);
  assert.equal(x.batchId,id);
  assert.equal(x.strategy,strategy);
  assert.equal(x.feasibleCount,expected);
  assert.equal(x.recommendations.length,5);
  assert.equal(new Set(x.recommendations.map(k=>k.locationId)).size,5);
  x.recommendations.forEach((v,i)=>{
    if(allowed) assert.ok(allowed.has(v.locationId),'Ineligible location '+v.locationId);
    assert.equal(v.rank,i+1);
    assert.ok(v.explanation?.trim() && v.locationId>0);
    if(strategy==='weighted_score') assert.ok(Number.isFinite(v.scoreBreakdown?.total));
  });
}
const round=x=>Number(x.toFixed(4));
function statistics(ms) {
  const sorted=[...ms].sort((a,b)=>a-b);
  const p=q=>sorted[Math.ceil(q*sorted.length)-1];
  return {avg:ms.reduce((a,b)=>a+b,0)/ms.length,median:(sorted[Math.floor((ms.length-1)/2)]+sorted[Math.floor(ms.length/2)])/2,p95:p(.95),p99:p(.99),max:p(1)};
}
const rows=[];
const calls=()=>Number(sql("SELECT coalesce(sum(calls),0) FROM pg_stat_statements WHERE userid='warehouse_app'::regrole AND dbid=(SELECT oid FROM pg_database WHERE datname=current_database()) AND query ~* '^([[:space:]]|/[*].*[*]/)*select'"));
const indexes=()=>JSON.parse(sql("SELECT coalesce(json_object_agg(indexrelname,idx_scan),'{}')::text FROM pg_stat_user_indexes WHERE schemaname='public' AND relname IN ('locations','products','batches','zones','compat_conflicts','strategy_configs','users','classification_runs','product_classes')"));
async function series(n,c,id,strategy,token,eligible) {
  const allowed=occupancy?eligible[c-1]:undefined;
  const expected=allowed?allowed.size:n-(c===3?4:3);
  const route='/api/recommendations/batches/'+id+'?topN=5&strategy='+strategy;
  for(let i=0;i<warm;i++) validate(await request(route,token),id,strategy,expected,allowed);
  const beforeQueries=diagnostic?.snapshot();
  const startCalls=calls(), ms=[];
  for(let i=1;i<=count;i++) {
    let r;
    try {
      r=await request(route,token);
      validate(r,id,strategy,expected,allowed);
    } catch(e) {
      add('requests.csv',[n,'C'+c,strategy,i,r?.status||0,r?.ms??'','FAIL']);
      throw new Error('Invalid response at '+[n,c,strategy,i,r?.status].join('/')+' '+e.message.slice(0,120));
    }
    ms.push(r.ms);
    add('requests.csv',[n,'C'+c,strategy,i,r.status,r.ms,'OK']);
  }
  const selects=(calls()-startCalls)/count;
  assert.ok(selects>0,'Missing SQL telemetry');
  if(diagnostic) diagnostic.record(beforeQueries,diagnostic.snapshot(),{locations:n,occupancy_pct:pct,case:'C'+c,strategy,requests:count,feasible:expected});
  const metrics=statistics(ms);
  rows.push({n,c,pct,expected,strategy,selects,...metrics});
  add('summary.csv',[n,'C'+c,strategy,expected,count,0,...Object.values(metrics).map(round),selects]);
  console.log(n,'C'+c,strategy,'P95',round(metrics.p95),'ms, SELECT/request',selects);
}
function report() {
  const referenceRows=rows.filter(x=>x.n===1000);
  assert.equal(referenceRows.length,9);
  const worst=Math.max(...referenceRows.map(x=>x.p95));
  let review=false;
  const lines=['| Case | Strategy | P95 by size (ms) | Max growth / size growth | SELECT/request range |','|---|---|---|---:|---|'];
  for(const last of referenceRows){
    const group=rows.filter(x=>x.c===last.c&&x.strategy===last.strategy).sort((a,b)=>a.n-b.n);
    const growth=Math.max(...group.slice(1).map((x,i)=>(x.p95/group[i].p95)/(x.n/group[i].n)));
    const q=group.map(x=>x.selects);
    if(growth>1||Math.max(...q)>Math.min(...q)) review=true;
    lines.push('| C'+last.c+' | '+last.strategy+' | '+group.map(x=>round(x.p95)).join(' / ')+' | '+round(growth)+' | '+Math.min(...q)+'–'+Math.max(...q)+' |');
  }
  const verdict=smoke?'SMOKE ONLY':worst<=1000?'PASS':'FAIL';
  const scale=smoke?'SMOKE ONLY':review?'REVIEW':'Consistent with the measured growth criterion';
  save('report.md',['# Recommendation benchmark',cfg.project+' · '+new Date().toISOString(),
    'NFR1: **'+verdict+'**. Worst P95 at 1,000 locations: '+round(worst)+' ms. Limit: 1,000 ms per series.',
    ...(extended ? ['Exploratory scale test. NFR1 applies only at 1,000 locations. One serial client and one occupied location.',
      ...sizes.filter(n=>n!==1000).sort((a,b)=>a-b).map(n=>{
        const subset=rows.filter(x=>x.n===n);
        assert.equal(subset.length,9);
        const slowest=subset.reduce((a,b)=>a.p95>b.p95?a:b);
        return n+' locations: worst P95 '+round(slowest.p95)+' ms (C'+slowest.c+', '+slowest.strategy+').';
      })] : []),
    (extended?'NFR9 (additional series): **':'NFR9: **')+scale+'**. Inspect indexes.csv for actual index scan deltas. A finite sample cannot prove an asymptotic bound.',
    'Sizes: '+sizes.join(', ')+'. Top 5. Per series: '+warm+' warm-ups, '+count+' measured. '+rows.length*count+' measured, 0 errors.',
    lines.join('\n'),'Each ratio compares adjacent P95 growth with active location growth. Values above 1 or varying SELECT counts trigger review. Index scans include warm-up. No concurrent traffic was generated.',
    'Node '+process.version+' · '+os.platform()+' '+os.release()+' · '+os.cpus()[0].model+' · '+Math.round(os.totalmem()/2**30)+' GiB host RAM · PostgreSQL '+sql('SHOW server_version')].join('\n\n')+'\n');
  console.log('NFR1:',verdict,'NFR9:',scale);
}
async function run(){
  save('report.md','# INCOMPLETE - no verdict\n');
  save('requests.csv','locations,case,strategy,iteration,http_status,ms,result'+(occupancy?',occupancy_pct':'')+'\n');
  save('summary.csv','locations,case,strategy,feasible,requests,errors,avg_ms,median_ms,p95_ms,p99_ms,max_ms,selects_per_request'+(occupancy?',occupancy_pct':'')+'\n');
  save('indexes.csv','locations,index_name,scan_delta'+(occupancy?',occupancy_pct':'')+'\n');
  assert.equal(sql('SELECT current_database()'),'warehouse_slotting_nfr');
  const ids=sql(source('fixture.sql')).split(',').map(Number);
  assert.ok(ids.length===3&&ids.every(Number.isSafeInteger));
  if(diagnostic) await diagnostic.init(sizes,warm,count);
  for (const n of sizes) {
    console.log("Active locations:",n);
    if(diagnostic){
      const current=Number(sql('SELECT count(*) FROM locations WHERE is_active'));
      assert.ok(Number.isSafeInteger(current)&&current>0);
      const fixture=current>n?'nfr9-shrink.sql':'grow.sql';
      assert.equal(sql(source(fixture).replace('__SIZE__',String(n))),String(n));
      // Normalize dead tuples/physical size between growth orders on this isolated test DB.
      // No vacuum, plan logging, or other diagnostic SQL runs during a timed HTTP request.
      sql('VACUUM (FULL, ANALYZE) locations;');
      sql('VACUUM (FULL, ANALYZE) batches;');
    }else{
      assert.equal(sql(source('grow.sql').replace('__SIZE__',String(n))),String(n));
    }
    for(const level of occupancy?[50,80,95]:[0]){
      pct=level;
      let eligible;
      if(occupancy){
        console.log('Occupied addresses:',pct+'%');
        const setup=source('occupancy.sql').replace('__SIZE__',String(n)).replace('__PCT__',String(pct));
        eligible=candidates(n,pct,JSON.parse(sql(setup)));
      }
      const auth=await request('/api/auth/login');
      assert.equal(auth.status,200);
      const token=JSON.parse(auth.body).accessToken;
      assert.ok(token);
      if(diagnostic) diagnostic.metrics({locations:n,occupancy_pct:pct,point:"before"});
      const before=indexes();
      for(let i=0;i<3;i++) for(const strategy of strategies) await series(n,i+1,ids[i],strategy,token,eligible);
      await new Promise(resolve=>setTimeout(resolve,1200));
      const after=indexes();
      for(const [key,value] of Object.entries(after)) add('indexes.csv',[n,key,value-(before[key]||0)]);
      // Preserve baseline behavior; in diagnostic mode zero observed index deltas
      // are evidence to review rather than grounds to discard a completed series.
      if(!diagnostic)assert.ok(Object.keys(after).some(k=>after[k]>before[k]),'No index scans captured');
      if(diagnostic){
        diagnostic.metrics({locations:n,occupancy_pct:pct,point:"after"});
        const extra=[];
        for(let i=0;i<3;i++)for(const strategy of strategies){
          const c=i+1,id=ids[i],allowed=occupancy?eligible[i]:undefined;
          const expected=allowed?allowed.size:n-(c===3?4:3);
          extra.push({c,strategy,run:async()=>validate(await request('/api/recommendations/batches/'+id+'?topN=5&strategy='+strategy,token),id,strategy,expected,allowed)});
        }
        await diagnostic.plans(n,pct,extra);
      }
    }
  }
  if(occupancy) save('report.md',occupancyReport(rows));
  else report();
  if(diagnostic)diagnostic.finish(rows,sizes.length*(occupancy?3:1),smoke);
}
try { await run(); } finally { agent.destroy(); }
