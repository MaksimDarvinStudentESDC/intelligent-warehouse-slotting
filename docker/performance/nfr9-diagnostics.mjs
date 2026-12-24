import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { execFileSync, spawnSync } from 'node:child_process';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';

const sleep=ms=>new Promise(r=>setTimeout(r,ms));
const numeric=['calls','rows','total_exec_time','shared_blks_hit','shared_blks_read','temp_blks_read','temp_blks_written'];

export function orderedSizes(input,order){
  const values=[...input].sort((a,b)=>a-b);
  if(order==='Descending') return values.reverse();
  if(order==='Mixed' && values.length>2) {
    // Predefined permutation, not chosen from observed performance.
    const middle=Math.floor(values.length/2);
    return [values[middle],...values.slice(middle+1).reverse(),...values.slice(0,middle)];
  }
  assert.ok(['Ascending','Mixed'].includes(order),'Unknown size order');
  return values;
}
export function deltaStats(before,after){
  const pairs=new Map(before.map(x=>[x.queryid+'|'+x.toplevel,x]));
  for(const old of before) assert.ok(after.some(x=>x.queryid===old.queryid&&x.toplevel===old.toplevel),
    'pg_stat_statements row disappeared; incomplete SQL telemetry');
  return after.flatMap(x=>{
    const old=pairs.get(x.queryid+'|'+x.toplevel);
    const d=Object.fromEntries(numeric.map(k=>[k,Number(x[k])-Number(old?.[k]??0)]));
    for(const k of numeric) assert.ok(Number.isFinite(d[k])&&d[k]>=0,'Invalid SQL counters: '+k);
    return d.calls>0?[{queryid:x.queryid,toplevel:x.toplevel,query:x.query,...d}]:[];
  });
}
export function growthRows(rows){
  const groups=new Map();
  for(const r of rows){
    const key=[r.pct,r.c,r.strategy].join('|');
    if(!groups.has(key))groups.set(key,[]);
    groups.get(key).push(r);
  }
  const growth=[];
  for(const group of groups.values()){
    group.sort((a,b)=>a.n-b.n);
    for(let i=1;i<group.length;i++){
      const a=group[i-1],b=group[i];
      assert.ok(b.n>a.n&&b.expected>a.expected&&a.p95>0&&b.p95>0,'Non-comparable series');
      const p95Growth=b.p95/a.p95, activeGrowth=b.n/a.n, feasibleGrowth=b.expected/a.expected;
      const activeRatio=p95Growth/activeGrowth, feasibleRatio=p95Growth/feasibleGrowth;
      growth.push({occupancy_pct:a.pct,case:'C'+a.c,strategy:a.strategy,n1:a.n,n2:b.n,
        feasible1:a.expected,feasible2:b.expected,p95_1_ms:a.p95,p95_2_ms:b.p95,
        p95_growth:p95Growth,active_growth:activeGrowth,feasible_growth:feasibleGrowth,
        ratio_active:activeRatio,ratio_feasible:feasibleRatio,selects1:a.selects,selects2:b.selects,
        result:activeRatio>1||feasibleRatio>1||a.selects!==b.selects?'REVIEW':'CONSISTENT'});
    }
  }
  return growth;
}
// PostgreSQL stderr logs use one prefix on each entry; continuation lines have no timestamp.
// Only plan entries from the isolated application role are retained. The whole log is never saved.
const entryStart=/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}/;
export function extractPlanEntries(log,beg,end){
  const lines=log.split(/\r?\n/);
  const a=lines.findIndex(x=>x.includes('LOG:')&&x.includes(beg));
  const b=lines.findIndex((x,i)=>i>a&&x.includes('LOG:')&&x.includes(end));
  assert.ok(a>=0&&b>a,'PostgreSQL plan capture markers missing');
  const plans=[];
  let capture;
  for(const line of lines.slice(a+1,b)){
    if(entryStart.test(line)){
      if(capture)plans.push(capture.join('\n'));
      capture=/warehouse_app@warehouse_slotting_nfr\s+LOG:\s+duration:.*\bplan:/i.test(line)?[line]:null;
    }else if(capture)capture.push(line);
  }
  if(capture)plans.push(capture.join('\n'));
  return plans;
}

export function createDiagnostics(cfg,sql,file){
  assert.ok(cfg.nfr9===true);
  assert.ok(['npipe:////./pipe/docker_engine','npipe:////./pipe/dockerDesktopLinuxEngine','unix:///var/run/docker.sock'].includes(cfg.endpoint),'Not an approved local Docker endpoint');
  const db=cfg.project+'-db';
  const docker=(args,timeout=60000)=>execFileSync(cfg.docker,['--host',cfg.endpoint,...args],{encoding:'utf8',timeout,maxBuffer:16*1024*1024}).trim();
  const write=(name,text)=>fs.writeFileSync(file(name),text);
  const append=(name,value)=>fs.appendFileSync(file(name),JSON.stringify(value)+'\n');
  const safe=text=>text.split(cfg.password).join('[REDACTED]');
  function ownership(){
    const labels=JSON.parse(docker(['inspect','--format','{{json .Config.Labels}}',db]));
    assert.equal(labels['com.docker.compose.project'],cfg.project);
    assert.equal(labels['com.docker.compose.service'],'postgres');
    const mounts=JSON.parse(docker(['inspect','--format','{{json .Mounts}}',db]));
    assert.equal(mounts.length,1);
    assert.equal(mounts[0].Name,cfg.project+'_warehouse_postgres_data');
    assert.equal(mounts[0].Destination,'/var/lib/postgresql/data');
    assert.equal(sql('SELECT current_database()'),'warehouse_slotting_nfr');
    assert.equal(sql("SELECT count(*) FROM warehouses WHERE name LIKE 'nfr_%'"),'1');
  }
  // ALTER SYSTEM is restricted to this fresh owned test volume. Reload affects current pooled sessions.
  async function setPlans(on){
    sql("ALTER SYSTEM SET auto_explain.log_min_duration = '"+(on?'0':'-1')+"';\n"+
        "ALTER SYSTEM SET auto_explain.log_analyze = '"+(on?'on':'off')+"';\n"+
        "SELECT pg_reload_conf();");
    for(let i=0;i<30;i++){
      const actual=sql("SELECT (SELECT setting FROM pg_settings WHERE name='auto_explain.log_min_duration'), (SELECT setting FROM pg_settings WHERE name='auto_explain.log_analyze')");
      if(actual===(on?'0|on':'-1|off')){await sleep(1000);return;}
      await sleep(250);
    }
    throw new Error('auto_explain configuration reload not confirmed');
  }
  function mark(value){
    assert.match(value,/^NFR9_[A-Z0-9_]+$/);
    sql("DO $$ BEGIN RAISE LOG '"+value+"'; END $$;");
  }
  function allLog(){
    const r=spawnSync(cfg.docker,['--host',cfg.endpoint,'logs',db],{encoding:'utf8',timeout:60000,maxBuffer:32*1024*1024});
    assert.equal(r.status,0,'Cannot obtain PostgreSQL log from isolated container');
    // Both markers and plans are emitted to the same PostgreSQL log stream.
    return [r.stderr||'',r.stdout||''];
  }
  const snapshot=()=>JSON.parse(sql(`SELECT coalesce(json_agg(t),'[]')::text
    FROM (SELECT queryid::text,toplevel,query,calls,rows,total_exec_time,
    shared_blks_hit,shared_blks_read,temp_blks_read,temp_blks_written
    FROM pg_stat_statements
    WHERE userid='warehouse_app'::regrole AND dbid=(SELECT oid FROM pg_database WHERE datname=current_database())
      AND query ~* '^([[:space:]]|/[*].*[*]/)*(select|with)([[:space:]]|$)'
    ORDER BY queryid,toplevel) t`));
  let backend;
  function metrics(tag){
    // Diagnostic snapshots only; this sampling is deliberately outside timed HTTP requests.
    const result={tag,utc:new Date().toISOString(),hostFreeBytes:os.freemem()};
    try{
      if(!backend){
        const ids=docker(['ps','-q','--filter','label=com.docker.compose.project='+cfg.project,'--filter','label=com.docker.compose.service=backend']).split(/\r?\n/).filter(Boolean);
        assert.equal(ids.length,1); backend=ids[0];assert.match(backend,/^[a-f0-9]{12,64}$/);
      }
      const raw=docker(['exec',backend,'curl','-fsS','--max-time','5','http://127.0.0.1:9091/actuator/prometheus'],15000);
      result.metrics=raw.split(/\r?\n/).filter(x=>/^(jvm_gc_pause_seconds_(count|sum|max)|jvm_gc_memory_allocated_bytes_total|jvm_memory_used_bytes|process_cpu_usage|system_cpu_usage|process_uptime_seconds)(\{|\s)/.test(x));
      assert.ok(result.metrics.length>0,'No expected JVM/CPU metrics');
      result.available=true;
    }catch{result.available=false;result.note='Optional management metrics unavailable; do not infer GC or CPU cause.';}
    append('jvm-snapshots.jsonl',result);
  }
  async function init(sizes,warm,count){
    ownership();
    assert.match(cfg.revision,/^[0-9a-f]{40,64}$/);
    // log parameter values suppressed; only extra diagnostic requests are planned/logged.
    sql("ALTER SYSTEM SET auto_explain.log_parameter_max_length='0';\n"+
        "ALTER SYSTEM SET auto_explain.log_buffers='on';\n"+
        "ALTER SYSTEM SET auto_explain.log_timing='off';\n"+
        "ALTER SYSTEM SET auto_explain.log_format='text';\n"+
        "ALTER SYSTEM SET auto_explain.log_nested_statements='off';\n"+
        "ALTER SYSTEM SET auto_explain.sample_rate='1';\n"+
        "SELECT pg_reload_conf();");
    await setPlans(false);
    assert.equal(sql("SELECT current_setting('auto_explain.log_parameter_max_length'),current_setting('auto_explain.log_buffers'),current_setting('auto_explain.log_timing')"),'0|on|off');
    const names=['measure.mjs','nfr9-diagnostics.mjs','nfr9-shrink.sql','nfr9-overlay.yml','fixture.sql','grow.sql','occupancy.sql','occupancy.mjs','chart.mjs','../test-nfr-performance.ps1'];
    const hashes=Object.fromEntries(names.map(x=>[x,createHash('sha256').update(fs.readFileSync(new URL(x,import.meta.url))).digest('hex')]));
    write('nfr9-metadata.json',JSON.stringify({revision:cfg.revision,trackedStatus:cfg.trackedStatus,sourceScope:'Local build; untracked files may be present.',project:cfg.project,
      mode:cfg.mode,order:cfg.order,sizes,warm,count,node:process.version,platform:os.platform(),osRelease:os.release(),cpu:os.cpus()[0].model,logicalCpus:os.cpus().length,hostRamBytes:os.totalmem(),postgres:sql('SHOW server_version'),
      scriptHashes:hashes,collectPlans:'Separate extra requests after measured samples, auto_explain disabled during timing',startedUtc:new Date().toISOString()},null,2)+'\n');
    write('query-stats.jsonl','');write('jvm-snapshots.jsonl','');write('nfr9-report.md','# INCOMPLETE - no NFR9 verdict\n');
    fs.mkdirSync(file('sql-plans'),{recursive:true});
  }
  function record(before,after,meta){
    const queries=deltaStats(before,after).map(q=>({...q,query:safe(q.query)}));
    assert.ok(queries.length>0,'No query-level SQL statistics');
    append('query-stats.jsonl',{...meta,queries,
      totalObservedSelectAndWithCalls:queries.reduce((sum,q)=>sum+q.calls,0),
      dbExecMsPerRequest:queries.reduce((sum,q)=>sum+q.total_exec_time,0)/meta.requests});
  }
  async function plans(n,pct,requests){
    ownership();
    const group='NFR9_'+n+'_'+pct;
    const cases=[];
    let logs;
    try{
      await setPlans(true);
      for(const req of requests){
        const id=group+'_C'+req.c+'_'+req.strategy.toUpperCase();
        mark(id+'_BEGIN');
        await req.run();
        mark(id+'_END');
        cases.push(id);
      }
      logs=allLog();
    } finally { await setPlans(false); }
    const captures=[];
    for(const id of cases){
      const log=logs.find(x=>x.includes(id+'_BEGIN')&&x.includes(id+'_END'));
      assert.ok(log,'No server log stream for '+id);
      const entries=extractPlanEntries(log,id+'_BEGIN',id+'_END');
      assert.ok(entries.some(p=>/\blocations\b/i.test(p)),'Missing actual candidate-location plan: '+id);
      if(/_C[23]_/.test(id))assert.ok(entries.some(p=>/\bcompat_conflicts\b/i.test(p)),'Missing compatibility plan: '+id);
      captures.push('===== '+id+' ('+entries.length+' app plans) =====\n'+entries.join('\n\n'));
    }
    write(path.join('sql-plans','N'+n+'-occupancy-'+pct+'.txt'),safe(captures.join('\n\n')+'\n'));
    console.log('NFR9 saved SQL plans:',n,pct);
  }
  function finish(rows,expectedGroups,smoke){
    assert.equal(rows.length,expectedGroups*9);
    const growth=growthRows(rows);
    const columns=Object.keys(growth[0]);
    const csv=[columns.join(','),...growth.map(r=>columns.map(k=>typeof r[k]==='number'?r[k].toFixed(6):r[k]).join(','))].join('\n')+'\n';
    write('nfr9-scaling.csv',csv);
    const review=growth.filter(r=>r.result==='REVIEW');
    write('nfr9-report.md',[
      '# NFR9 diagnostic run',cfg.revision+' · '+cfg.order+' · '+cfg.mode,
      'Completed series: '+rows.length+'. All response validations passed. '+expectedGroups+' SQL-plan groups retained.',
      'Growth comparisons: '+growth.length+'; REVIEW: '+review.length+'.',
      smoke?'**SMOKE ONLY — not acceptance evidence.**':'**'+(review.length?'REVIEW':'Consistent with the measured growth criterion')+' — manual SQL plan review still required.**',
      'Compare both active locations and actual feasible candidates for equal occupancy/case/strategy; any ratio above 1 or changed SELECT count requires review. No tolerance or removal of outliers is applied.',
      'SQL plans come from actual application queries in separate diagnostic requests after timing, with logging disabled during all measured requests. query-stats.jsonl contains deltas, not cumulative whole-run counts. dbExecMsPerRequest is a mean, not P95. JVM snapshots are outside measurements.',
      'Memory/ordering/cache effects remain possible. A finite sample does not prove a complexity bound. A sequential scan over most locations is not by itself a defect; inspect the plan. No final Verified claim is generated.',
      'Files: nfr9-metadata.json, nfr9-scaling.csv, query-stats.jsonl, jvm-snapshots.jsonl, sql-plans/, summary.csv, requests.csv, indexes.csv.'
    ].join('\n\n')+'\n');
  }
  return {init,snapshot,record,metrics,plans,finish};
}
