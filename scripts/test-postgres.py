#!/usr/bin/env python3
"""Isolated PostgreSQL tests, DB privileges and backup/restore. Never targets an existing DB."""
import argparse, base64, json, os, secrets, socket, subprocess, tempfile, time, urllib.request, urllib.parse, http.cookiejar
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
os.chdir(ROOT)
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output-dir', type=Path, default=ROOT / 'docs/test-results', help='Directory for this isolated test run and restore evidence')
OUT = parser.parse_args().output_dir.resolve()
OUT.mkdir(parents=True, exist_ok=True)
private = ROOT / '.local'
private.mkdir(mode=0o700, exist_ok=True)
name = 'campus-test-' + secrets.token_hex(5)
passwords = {k: secrets.token_urlsafe(32) for k in ['POSTGRES_PASSWORD', 'OWNER_PASSWORD', 'APP_DB_PASSWORD']}
envfile = private / (name + '.env')
fd = os.open(envfile, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
with os.fdopen(fd, 'w') as f:
 f.write('POSTGRES_DB=campus\nPOSTGRES_USER=postgres\n')
 for k,v in passwords.items(): f.write(f'{k}={v}\n')

def run(args, **kw): return subprocess.run(args, check=True, text=True, **kw)
def sql(query, database='campus'):
 return subprocess.check_output(['docker','exec',name,'psql','-U','postgres','-d',database,'-At','-v','ON_ERROR_STOP=1','-c',query], text=True).strip()
app = None
try:
 run(['docker','run','--rm','-d','--name',name,'--env-file',str(envfile),'-p','127.0.0.1::5432','--tmpfs','/var/lib/postgresql/data','-v',str(ROOT/'deploy/init-db.sh')+':/docker-entrypoint-initdb.d/10-campus.sh:ro','postgres:17-alpine'], stdout=subprocess.DEVNULL)
 for _ in range(60):
  # pg_isready can succeed against initdb's temporary socket server; TCP must be ready.
  result = subprocess.run(['docker','exec',name,'pg_isready','-h','127.0.0.1','-U','postgres','-d','campus'],capture_output=True)
  if result.returncode == 0: break
  time.sleep(1)
 else: raise RuntimeError('PostgreSQL did not become ready')
 port = json.loads(subprocess.check_output(['docker','inspect',name]))[0]['NetworkSettings']['Ports']['5432/tcp'][0]['HostPort']
 url = f'jdbc:postgresql://127.0.0.1:{port}/campus'
 env = os.environ.copy()
 if not env.get('JAVA_HOME') and Path('/usr/libexec/java_home').exists():
  detected = subprocess.run(['/usr/libexec/java_home','-v','21'],text=True,capture_output=True)
  if detected.returncode == 0: env['JAVA_HOME'] = detected.stdout.strip()
 if env.get('JAVA_HOME'): env['PATH'] = env['JAVA_HOME'] + '/bin:' + env['PATH']
 env.update(MIGRATION_URL=url,MIGRATION_USER='edu_owner',MIGRATION_PASSWORD=passwords['OWNER_PASSWORD'])
 with (OUT/'postgres-migration.log').open('w') as log:
  run(['java','-jar','backend/target/campus-backend-1.0.0.jar','migrate'],env=env,stdout=log,stderr=subprocess.STDOUT)
 env.update(TEST_DATABASE_URL=url,TEST_DATABASE_USER='edu_app',TEST_DATABASE_PASSWORD=passwords['APP_DB_PASSWORD'],TEST_FLYWAY_ENABLED='false',TEST_ADMIN_URL=url,TEST_ADMIN_USER='edu_owner',TEST_ADMIN_PASSWORD=passwords['OWNER_PASSWORD'])
 with (OUT/'postgres-tests.log').open('w') as log:
  run(['mvn','-B','-f','backend/pom.xml','verify'],env=env,stdout=log,stderr=subprocess.STDOUT)
 # Backups exclude live sessions; credentials/keys are managed separately.
 backup = private / 'test-backup.dump'
 with backup.open('wb') as f:
  run(['docker','exec',name,'pg_dump','-U','postgres','-d','campus','-Fc','-T','public.spring_session','-T','public.spring_session_attributes'],stdout=f)
 os.chmod(backup,0o600)
 sql('CREATE DATABASE campus_restore OWNER edu_owner;', 'postgres')
 with backup.open('rb') as f:
  run(['docker','exec','-i',name,'pg_restore','-U','postgres','-d','campus_restore','--exit-on-error'],stdin=f,stdout=subprocess.DEVNULL)
 checked=[]
 for table in ['app_user','department','course','course_offering','enrollment','grade','audit_event','grade_revision','privacy_request']:
  query=f"SELECT count(*),md5(coalesce(string_agg(r::text,',' ORDER BY r::text),'')) FROM (SELECT row_to_json(t) r FROM {table} t) x"
  assert sql(query)==sql(query,'campus_restore'), f'Restore mismatch: {table}'
  checked.append(table)
 # Session tables must be recreated without restoring live session bytes.
 session_sql=(ROOT/'backend/src/main/resources/db/migration/common/V2__sessions.sql').read_text()
 run(['docker','exec','-i',name,'psql','-U','edu_owner','-d','campus_restore','-v','ON_ERROR_STOP=1'],input=session_sql,stdout=subprocess.DEVNULL)
 sql('GRANT SELECT,INSERT,UPDATE,DELETE ON spring_session,spring_session_attributes TO edu_app','campus_restore')
 with socket.socket() as s: s.bind(('127.0.0.1',0)); api_port=s.getsockname()[1]
 env.update(SPRING_PROFILES_ACTIVE='postgres',DB_URL=url.replace('/campus','/campus_restore'),DB_USER='edu_app',DB_PASSWORD=passwords['APP_DB_PASSWORD'],APP_ENCRYPTION_KEY=base64.b64encode(bytes(range(32))).decode(),APP_LOOKUP_KEY=base64.b64encode(bytes(range(32,64))).decode(),PORT=str(api_port),BOOTSTRAP_LOGIN='')
 with (private/'restore-api.log').open('w') as log:
  app=subprocess.Popen(['java','-jar','backend/target/campus-backend-1.0.0.jar'],env=env,stdout=log,stderr=subprocess.STDOUT)
  base=f'http://127.0.0.1:{api_port}'
  for _ in range(60):
   try:
    with urllib.request.urlopen(base+'/health',timeout=2) as response: assert response.status==200
    break
   except Exception:
    if app.poll() is not None: raise RuntimeError('Restored API failed; inspect .local/restore-api.log')
    time.sleep(1)
  else: raise RuntimeError('Restored API timed out')
  opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
  token=json.load(opener.open(base+'/api/v1/auth/csrf'))['token']
  req=urllib.request.Request(base+'/api/v1/auth/login',data=urllib.parse.urlencode({'loginName':'admin','password':'Test-Password-2026!'}).encode(),headers={'X-CSRF-TOKEN':token,'Content-Type':'application/x-www-form-urlencoded'})
  with opener.open(req) as response: assert response.status==200
  restored=json.load(opener.open(base+'/api/v1/me'))
  assert restored['email']=='admin@example.test' and restored['fullName']=='admin Name'
 result={'database':'PostgreSQL 17','runtimeRole':'edu_app','restoreTablesCompared':checked,'restoredEncryptedProfileReadable':True,'liveSessionsRestored':False}
 (OUT/'postgres-restore.json').write_text(json.dumps(result,indent=2)+'\n')
 print('PostgreSQL tests, restricted runtime privileges and backup/restore passed.')
finally:
 if app is not None:
  app.terminate()
  try: app.wait(timeout=10)
  except subprocess.TimeoutExpired: app.kill();app.wait()
 subprocess.run(['docker','rm','-f',name],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 envfile.unlink(missing_ok=True)
