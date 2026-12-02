#!/usr/bin/env python3
"""Query OSV for resolved Maven runtime coordinates. Network/data coverage has limits."""
import datetime, json, re, urllib.request
from pathlib import Path
root=Path(__file__).resolve().parents[1]
lines=(root/'backend/target/runtime-dependencies.txt').read_text().splitlines()
packages=[]
for line in lines:
 match=re.match(r'\s+([\w.\-]+):([\w.\-]+):jar:([^: ]+):(compile|runtime)\b',line)
 if match:
  group,artifact,version,scope=match.groups()
  packages.append({'package':{'ecosystem':'Maven','name':group+':'+artifact},'version':version})
if not packages: raise SystemExit('Run mvn dependency:list -DincludeScope=runtime -DoutputFile=target/runtime-dependencies.txt first')
results=[[] for _ in packages]
pending=list(enumerate(packages))
while pending:
 request=urllib.request.Request('https://api.osv.dev/v1/querybatch',data=json.dumps({'queries':[p for _,p in pending]}).encode(),headers={'Content-Type':'application/json'})
 with urllib.request.urlopen(request,timeout=60) as response: batch=json.load(response)['results']
 next_page=[]
 for (index,query),result in zip(pending,batch):
  results[index].extend(result.get('vulns',[]))
  if result.get('next_page_token'): next_page.append((index,dict(query,page_token=result['next_page_token'])))
 pending=next_page
report={'checkedAt':datetime.datetime.now(datetime.timezone.utc).isoformat(),'source':'https://api.osv.dev/v1/querybatch','scope':'Maven runtime; excludes build/test plugins and container OS','packagesChecked':len(packages),'matches':[dict(package=p['package']['name'],version=p['version'],advisories=r) for p,r in zip(packages,results) if r]}
(root/'docs/test-results/dependency-audit.json').write_text(json.dumps(report,indent=2)+'\n')
print(f"OSV checked {len(packages)} packages; {len(report['matches'])} package versions matched advisories.")
