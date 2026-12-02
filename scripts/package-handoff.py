#!/usr/bin/env python3
"""Build a clean handoff archive from explicit paths and reject local secret leakage."""
import hashlib, json, os, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
os.chdir(ROOT)
jar=Path('backend/target/campus-backend-1.0.0.jar')
if not jar.is_file():raise SystemExit('Build the backend first: bash scripts/build.sh')
selected=[Path(p) for p in ['README.md','.gitignore','Dockerfile','.dockerignore','compose.yml','backend/pom.xml']]
for folder in ['backend/src','scripts','docs','frontend-example','deploy','.github']:
 selected.extend(p for p in Path(folder).rglob('*') if p.is_file() and '__pycache__' not in p.parts and p.name!='.DS_Store')
selected.append(jar)
secrets=[]
for p in Path('.local').glob('*.env'):
 for line in p.read_text().splitlines():
  if '=' not in line:continue
  key,value=line.split('=',1)
  if key.endswith('_PASSWORD') or key in {'APP_ENCRYPTION_KEY','APP_LOOKUP_KEY'}:secrets.append(value.encode())
for p in Path('.local').glob('*accounts.json'):
 for account in json.loads(p.read_text()).values():secrets.append(account['password'].encode())
for p in selected:
 if p==jar:continue
 data=p.read_bytes()
 if any(secret and secret in data for secret in secrets):raise SystemExit('Local secret detected in '+str(p))
out=Path('dist/zhang-kailin-backend-1.0.0.zip');out.parent.mkdir(exist_ok=True)
manifest=[]
with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for p in sorted(selected):
  z.write(p,arcname='zhang-kailin-backend/'+p.as_posix())
  manifest.append({'path':p.as_posix(),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()})
 z.writestr('zhang-kailin-backend/MANIFEST.json',json.dumps(manifest,indent=2)+'\n')
with zipfile.ZipFile(out) as z:
 assert z.testzip() is None
 assert not any('/.local/' in p or '/archive/' in p or '/.secrets/' in p for p in z.namelist())
digest=hashlib.sha256(out.read_bytes()).hexdigest()
Path(str(out)+'.sha256').write_text(digest+'  '+out.name+'\n')
print(f'Created {out} ({out.stat().st_size / 1024 / 1024:.1f} MiB), {len(selected)} files, no local secrets.')
