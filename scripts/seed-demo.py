#!/usr/bin/env python3
"""Create synthetic demo data via real HTTP and validate the complete four-role workflow."""
import argparse, datetime as dt, http.cookiejar, json, os, secrets, subprocess, sys, urllib.request, urllib.parse, urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
os.chdir(ROOT)
p=argparse.ArgumentParser()
p.add_argument('--url',default='http://localhost:8085')
p.add_argument('--env-file',default='.local/demo.env')
p.add_argument('--credentials',default='.local/demo-accounts.json')
p.add_argument('--report', default='docs/test-results/http-smoke.json')
p.add_argument('--minimum-students', type=int, default=20)
a=p.parse_args()
values=dict(line.strip().split('=',1) for line in Path(a.env_file).read_text().splitlines() if line.strip() and not line.startswith('#'))
credential_path=Path(a.credentials)
if credential_path.exists(): raise SystemExit('Credential file already exists. Do not reseed an existing demo. See docs/05-operations.md for starting a separate instance.')
credential_path.parent.mkdir(parents=True,exist_ok=True)
state={}
def checkpoint():
 fd=os.open(credential_path,os.O_WRONLY|os.O_CREAT|os.O_TRUNC,0o600)
 with os.fdopen(fd,'w') as f: json.dump(state,f,indent=2);f.write('\n')
class Api:
 def __init__(self): self.opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()));self.token=None
 def request(self,method,path,body=None,form=False):
  headers={}
  if method!='GET':
   if not self.token: self.token=self.request('GET','/auth/csrf')['token']
   headers['X-CSRF-TOKEN']=self.token
  data=None
  if body is not None:
   headers['Content-Type']='application/x-www-form-urlencoded' if form else 'application/json'
   data=(urllib.parse.urlencode(body) if form else json.dumps(body)).encode()
  elif method=='POST': data=b''
  req=urllib.request.Request(a.url.rstrip('/')+'/api/v1'+path,data=data,headers=headers,method=method)
  try:
   with self.opener.open(req,timeout=20) as response:
    value=response.read();return json.loads(value) if value else None
  except urllib.error.HTTPError as error:
   detail=json.load(error)
   raise RuntimeError(f'{method} {path}: HTTP {error.code} {detail.get("code")}') from None
 def login(self,login,password):
  self.token=None
  me=self.request('POST','/auth/login',{'loginName':login,'password':password},True)
  self.token=None;self.token=self.request('GET','/auth/csrf')['token'];return me
 def rotate(self,login,old):
  new=secrets.token_urlsafe(24)
  self.request('POST','/auth/password',{'currentPassword':old,'newPassword':new})
  state[login]['password']=new;checkpoint()
  return self.login(login,new)
admin=Api();login=values.get('BOOTSTRAP_LOGIN','admin');initial=values['BOOTSTRAP_PASSWORD']
me=admin.login(login,initial)
state[login]={'role':'ADMIN','id':me['id'],'password':initial};checkpoint()
if me['mustChangePassword']: admin.rotate(login,initial)
clients={}
for name,role in [('registrar','REGISTRAR'),('teacher','TEACHER'),('student','STUDENT'),('student2','STUDENT')]:
 password=secrets.token_urlsafe(24)
 user=admin.request('POST','/admin/users',{'loginName':name,'role':role,'fullName':f'Demo {role.title()}'+(' Two' if name=='student2' else ''),'email':name+'@example.test','phone':'+375000004567' if role=='STUDENT' else None,'initialPassword':password})
 state[name]={'role':role,'id':user['id'],'password':password};checkpoint()
 client=Api();client.login(name,password);client.rotate(name,password);clients[name]=client
staff=clients['registrar'];teacher=clients['teacher'];student=clients['student']
dep=staff.request('POST','/academic/departments',{'code':'CS','name':'Computer Science','active':True})
klass=staff.request('POST','/academic/classes',{'departmentId':dep['id'],'code':'CS26','name':'Computer Science 2026','entryYear':2026})
for name in ['student','student2']:
 staff.request('POST','/academic/students',{'userId':state[name]['id'],'studentNumber':'S2026001' if name=='student' else 'S2026002','classId':klass['id']})
staff.request('POST','/academic/teachers',{'userId':state['teacher']['id'],'employeeNumber':'T2026001','departmentId':dep['id']})
now=dt.datetime.now(dt.timezone.utc)
term=staff.request('POST','/academic/terms',{'code':'DEMO-TERM','name':'Demonstration term','startsOn':now.date().isoformat(),'endsOn':(now+dt.timedelta(days=120)).date().isoformat(),'enrollmentOpensAt':(now-dt.timedelta(days=1)).isoformat(),'enrollmentClosesAt':(now+dt.timedelta(days=60)).isoformat()})
examples={}
for index,(code,name) in enumerate([('SEC101','Database Security'),('WEB201','Web Application Development')]):
 course=staff.request('POST','/academic/courses',{'departmentId':dep['id'],'code':code,'name':name,'description':'Synthetic graduation project demonstration course.','credits':3,'active':True})
 offering=staff.request('POST','/offerings',{'courseId':course['id'],'termId':term['id'],'teacherId':state['teacher']['id'],'section':'A','capacity':30,'meetings':[{'weekday':1+index*2,'startPeriod':1,'endPeriod':2,'room':'A101'}]})
 offering=staff.request('POST',f'/offerings/{offering["id"]}/state',{'status':'OPEN','expectedVersion':0})
 enrollment=student.request('POST',f'/offerings/{offering["id"]}/enrollments')
 if index==0:
  staff.request('POST',f'/offerings/{offering["id"]}/state',{'status':'CLOSED','expectedVersion':1})
  teacher.request('PUT',f'/offerings/{offering["id"]}/grades/{enrollment["id"]}',{'score':88,'expectedVersion':-1})
  assert student.request('GET','/me/grades')['total']==0
  teacher.request('POST',f'/offerings/{offering["id"]}/grades/publish')
  staff.request('POST',f'/academic/grades/{enrollment["id"]}/corrections',{'score':90,'expectedVersion':1,'reason':'Demo review: verified marking correction.'})
  grades=student.request('GET','/me/grades');assert grades['items'][0]['score']==90
  examples['publishedGrades']=grades
 else: examples['openOffering']=offering
examples['myEnrollments']=student.request('GET','/me/enrollments')
privacy=student.request('POST','/me/privacy-requests',{'type':'CORRECTION','details':'Synthetic example: please verify the spelling of my name.'})
admin.request('PATCH',f'/admin/users/{state["student"]["id"]}/name',{'fullName':'Demo Student Corrected'})
admin.request('POST',f'/admin/privacy-requests/{privacy["id"]}/resolution',{'status':'FULFILLED','response':'Verified the synthetic request and corrected the account name.'})
export=student.request('GET','/me/export');assert export['account']['fullName']=='Demo Student Corrected'
assert 'passwordHash' not in json.dumps(export)
examples['roster']=teacher.request('GET',f'/offerings/{offering["id"]}/roster')
with urllib.request.urlopen(a.url.rstrip('/')+'/api-docs') as response: spec=json.load(response)
Path('docs/openapi.json').write_text(json.dumps(spec,ensure_ascii=False,indent=2)+'\n')
Path('docs/api-examples.json').write_text(json.dumps(examples,ensure_ascii=False,indent=2)+'\n')
result={'rolesExercised':['ADMIN','REGISTRAR','TEACHER','STUDENT'],'syntheticAccounts':5,'draftGradeHidden':True,'publishedAndCorrectedScore':90,'exportOfEncryptedProfileReadable':True,'privacyNameCorrection':True,'openapiPaths':len(spec['paths'])}
student_report=Path(a.report).with_name('student-seed.json')
subprocess.run([
 sys.executable,'scripts/seed-students.py','--url',a.url,'--credentials',str(credential_path),
 '--minimum',str(a.minimum_students),'--report',str(student_report)
],check=True)
student_result=json.loads(student_report.read_text())
result['studentProfiles']=student_result['studentProfilesAfter']
result['syntheticAccounts']=3+student_result['studentProfilesAfter']
Path(a.report).write_text(json.dumps(result,indent=2)+'\n')
print('HTTP workflow passed; credentials saved privately to '+str(credential_path))
