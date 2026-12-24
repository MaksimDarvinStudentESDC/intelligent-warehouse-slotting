// SVG generated from summary.csv. Shared linear axes across compatibility cases.
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
const directory=process.argv[2];
const all=readFileSync(join(directory,'summary.csv'),'utf8').trim().split(/\r?\n/).slice(1).map(line=>{
  const [size,scenario,strategy,,,,,,p95]=line.split(',');
  return {pct:line.split(',')[12],x:Number(size),scenario,strategy,y:Number(p95)};
});
for(const pct of new Set(all.map(r=>r.pct))){
const data=all.filter(r=>r.pct===pct);
const sizes=[...new Set(data.map(r=>r.x))].sort((a,b)=>a-b);
const top=Math.max(4,4*Math.ceil(Math.max(...data.map(r=>r.y))/4));
const names=['nearest_feasible','pick_frequency','weighted_score'];
const colors=['#2364aa','#ba4a08','#017665'];
const title=pct?pct+"% occupied addresses":sizes.includes(10000)?'Extended scale test':sizes.length===5?'Recommendation latency':'Smoke test only';
const svg=[`<svg xmlns="http://www.w3.org/2000/svg" width="1180" height="510" viewBox="0 0 1180 510">
<rect width="1180" height="510" fill="#ffffff"/>
<g font-family="Arial,sans-serif" fill="#122d43">
<text x="34" y="46" font-size="27" font-weight="bold">${title}</text>
<text x="34" y="76" font-size="16">P95 in milliseconds · Top 5 · Serial HTTP requests</text>`];
names.forEach((s,i)=>svg.push(`<text x="${590+185*i}" y="48" font-size="16" fill="${colors[i]}" font-weight="bold">${s}</text>`));
for(let panel=0;panel<3;panel++){
 const left=65+385*panel, x=n=>left+310*(n-sizes[0])/(sizes.at(-1)-sizes[0]), y=t=>393-235*t/top;
 svg.push(`<text x="${left}" y="123" font-weight="bold" font-size="17">${['C1 · No group','C2 · Compatible','C3 · Incompatible'][panel]}</text>`);
 for(let j=0;j<=4;j++){
   const tick=top*j/4;
   svg.push(`<path d="M${left} ${y(tick)}h310" stroke="#d7e2ea"/><text x="${left-9}" y="${y(tick)+5}" font-size="13" text-anchor="end">${tick}</text>`);
 }
 for(const n of sizes) svg.push(`<text x="${x(n)}" y="${n===100?435:416}" font-size="13" text-anchor="middle">${n}</text>`);
 names.forEach((s,i)=>{
   const series=data.filter(r=>r.scenario==='C'+(panel+1)&&r.strategy===s).sort((a,b)=>a.x-b.x);
   svg.push(`<polyline fill="none" stroke="${colors[i]}" stroke-width="2.6" points="${series.map(r=>x(r.x)+','+y(r.y)).join(' ')}"/>`);
   for(const r of series)svg.push(`<circle cx="${x(r.x)}" cy="${y(r.y)}" fill="${colors[i]}" r="4"><title>${s}, ${r.x} locations: ${r.y} ms</title></circle>`);
 });
}
svg.push('<text x="590" y="481" font-size="16" text-anchor="middle">Active locations</text></g></svg>');
writeFileSync(join(directory,pct?'latency-'+pct+'.svg':'latency.svg'),svg.join('\n'));
}
