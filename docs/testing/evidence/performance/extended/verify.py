import csv,zipfile,io,itertools
from pathlib import Path
from collections import defaultdict
with open('comparison.csv','w',newline='') as f:
 w=csv.writer(f)
 w.writerow('run locations case strategy p95_ms p99_ms max_ms selects growth_ratio'.split())
 for p in sorted(Path('.').glob('warehouse*.zip'),reverse=True):
  z=zipfile.ZipFile(p)
  def read(name):return list(csv.DictReader(io.StringIO(z.read(p.stem+'/'+name+'.csv').decode())))
  d=defaultdict(dict)
  def key(r):return int(r['locations']),r['case'],r['strategy']
  for r in read('requests'):
   assert r['http_status']=='200' and r['result']=='OK'
   a=d[key(r)]
   i=int(r['iteration'])
   assert i not in a
   a[i]=float(r['ms'])
  assert set(d)==set(itertools.product([1000,5000,10000],['C1','C2','C3'],['nearest_feasible','pick_frequency','weighted_score']))
  s=read('summary')
  assert len(s)==27 and set(map(key,s))==set(d)
  prev={}
  for r in sorted(s,key=key):
   n,c,t=k=key(r)
   assert set(d[k])==set(range(1,101))
   a=sorted(d[k].values())
   for j,h in [(94,'p95_ms'),(98,'p99_ms'),(99,'max_ms')]:assert abs(a[j]-float(r[h]))<.000051
   q=float(r['selects_per_request'])
   g=''
   if (c,t) in prev:
    m,x,y=prev[c,t]
    assert q==y
    g=round(a[94]/x*m/n,5)
   prev[c,t]=n,a[94],q
   w.writerow([p.stem[-12:],n,c,t,*map(lambda x:round(x,4),[a[94],a[98],a[99]]),q,g])
   if n==10000:print(c,t,round(a[98],2),round(a[-1],2),q,g)
  for n in [1000,5000,10000]:
   print(n, max(max(v.values()) for k,v in d.items() if k[0]==n),[r['index_name'] for r in read('indexes') if int(r['locations'])==n and int(r['scan_delta'])>0])
