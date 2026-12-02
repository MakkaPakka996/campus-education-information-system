#!/usr/bin/env python3
"""Regression against an already seeded instance; adds a small synthetic teaching cycle."""
import argparse, datetime as dt, http.cookiejar, json, secrets, urllib.request, urllib.parse, urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('--url',default='http://localhost:8085');p.add_argument('--credentials',default='.local/demo-accounts.json');p.add_argument('--deployment', default='Docker / PostgreSQL 17');p.add_argument('--report', default='docs/test-results/http-regression.json');a=p.parse_args()
accounts=json.loads((ROOT/a.credentials).read_text())
class Client:
 def __init__(self,name):
  self.jar=http.cookiejar.CookieJar();self.opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar));self.token=None
  self.me=self.request('POST','/auth/login',{'loginName':name,'password':accounts[name]['password']},True)
  self.token=None
  self.request('GET','/auth/csrf')
  cookie=next(c for c in self.jar if c.name=='CAMPUSSESSION')
  assert cookie.has_nonstandard_attr('HttpOnly') and cookie.get_nonstandard_attr('SameSite')=='Lax'
 def request(self,method,path,body=None,form=False):
  headers={}
  if method!='GET':
   if not self.token:self.token=self.request('GET','/auth/csrf')['token']
   headers['X-CSRF-TOKEN']=self.token
  data=None
  if body is not None:
   headers['Content-Type']='application/x-www-form-urlencoded' if form else 'application/json'
   data=(urllib.parse.urlencode(body) if form else json.dumps(body)).encode()
  elif method=='POST':data=b''
  req=urllib.request.Request(a.url+'/api/v1'+path,data=data,headers=headers,method=method)
  with self.opener.open(req,timeout=20) as response:
   raw=response.read();return json.loads(raw) if raw else None
admin=Client('admin');staff=Client('registrar');teacher=Client('teacher');student=Client('student2')
assert admin.request('GET','/admin/users')['total']>=5
student_profiles=staff.request('GET','/academic/students?size=100')['total']
assert student_profiles>=20
try:student.request('GET','/admin/users');raise AssertionError('Student accessed admin users')
except urllib.error.HTTPError as error:assert error.code==403
code='VERIFY-'+secrets.token_hex(4).upper();now=dt.datetime.now(dt.timezone.utc)
department=staff.request('GET','/academic/departments')['items'][0]['id']
term=staff.request('POST','/academic/terms',{'code':code,'name':'HTTP verification term','startsOn':now.date().isoformat(),'endsOn':(now+dt.timedelta(days=30)).date().isoformat(),'enrollmentOpensAt':(now-dt.timedelta(days=1)).isoformat(),'enrollmentClosesAt':(now+dt.timedelta(days=10)).isoformat()})
course=staff.request('POST','/academic/courses',{'departmentId':department,'code':code,'name':'HTTP verification course','description':'Synthetic regression fixture','credits':2,'active':True})
o=staff.request('POST','/offerings',{'courseId':course['id'],'termId':term['id'],'teacherId':teacher.me['id'],'section':'A','capacity':1,'meetings':[{'weekday':5,'startPeriod':9,'endPeriod':10,'room':'VERIFY-ROOM'}]})
path='/offerings/'+o['id']
staff.request('POST',path+'/state',{'status':'OPEN','expectedVersion':0})
e=student.request('POST',path+'/enrollments')
staff.request('POST',path+'/state',{'status':'CLOSED','expectedVersion':1})
teacher.request('PUT',path+'/grades/'+e['id'],{'score':82,'expectedVersion':-1})
assert all(g['enrollmentId']!=e['id'] for g in student.request('GET','/me/grades')['items'])
teacher.request('POST',path+'/grades/publish')
staff.request('POST','/academic/grades/'+e['id']+'/corrections',{'score':85,'expectedVersion':1,'reason':'Verified synthetic marking correction.'})
assert next(g for g in student.request('GET','/me/grades')['items'] if g['enrollmentId']==e['id'])['score']==85
staff.request('POST',path+'/state',{'status':'ARCHIVED','expectedVersion':2})
assert student.request('GET','/me/export')['account']['id']==student.me['id']
student.request('POST','/auth/logout')
try:student.request('GET','/me');raise AssertionError('Logged out session remained usable')
except urllib.error.HTTPError as error:assert error.code==401
with urllib.request.urlopen(a.url+'/api-docs') as response:spec=json.load(response)
(ROOT/'docs/openapi.json').write_text(json.dumps(spec,ensure_ascii=False,indent=2)+'\n')
(ROOT/a.report).write_text(json.dumps({'framework':'Spring Boot 4.1.3','transport':'real HTTP','deployment':a.deployment,'executedAt':dt.datetime.now(dt.timezone.utc).isoformat(),'fourRoleLogin':True,'studentProfiles':student_profiles,'cookieHttpOnlyAndSameSiteLax':True,'studentAdminAccessDenied':True,'draftGradeHidden':True,'publishCorrectionAndArchive':True,'personalExport':True,'logoutRevokesSession':True,'openapiPaths':len(spec['paths'])},indent=2)+'\n')
print('Real HTTP regression passed: '+a.deployment)
