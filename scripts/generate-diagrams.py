#!/usr/bin/env python3
"""Editable SVG IDEF1X views. Identifying links migrate a parent key into the child PK."""
from html import escape
from pathlib import Path
OUT=Path(__file__).resolve().parents[1]/'docs/diagrams'
OUT.mkdir(parents=True,exist_ok=True)
class Diagram:
 def __init__(self,title,subtitle,width,height):
  self.w,self.h=width,height;self.nodes=[];self.edges=[]
  self.top=[f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}"><rect width="100%" height="100%" fill="#f7f9fc"/><style>text{{font-family:Arial,sans-serif;fill:#17283c}}.title{{font-size:29px;font-weight:700}}.entity{{font-size:19px;font-weight:700}}.field{{font-family:monospace;font-size:15px}}.note{{font-size:15px;fill:#536276}}</style>',f'<text x="40" y="45" class="title">{escape(title)}</text>',f'<text x="40" y="75" class="note">{escape(subtitle)}</text>']
 def entity(self,name,x,y,pk,fields,dependent=False,w=330):
  ph=len(pk)*24;h=54+ph+len(fields)*24+15
  parts=[f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{16 if dependent else 0}" fill="white" stroke="#294d6c" stroke-width="2"/>',f'<text x="{x+16}" y="{y+29}" class="entity">{name}</text>']
  for i,line in enumerate(pk):parts.append(f'<text x="{x+16}" y="{y+56+i*24}" class="field">{escape(line)}</text>')
  parts.append(f'<path d="M{x} {y+40+ph} H{x+w}" stroke="#294d6c"/>')
  for i,line in enumerate(fields):parts.append(f'<text x="{x+16}" y="{y+66+ph+i*24}" class="field">{escape(line)}</text>')
  self.nodes+=parts
  return h
 def edge(self,points,identifying=False,z=False,optional=False,label=None):
  dash='' if identifying else 'stroke-dasharray="8 5"'
  self.edges.append(f'<polyline points="{" ".join(f"{x},{y}" for x,y in points)}" fill="none" stroke="#52728f" stroke-width="2" {dash}/>')
  x,y=points[-1];self.edges.append(f'<circle cx="{x}" cy="{y}" r="5" fill="#294d6c"/>')
  if z:self.edges.append(f'<text x="{x-25 if points[-2][0]<x else x+10}" y="{y-10}" class="note">Z</text>')
  if optional:
   x,y=points[0];self.edges.append(f'<polygon points="{x},{y-7} {x+7},{y} {x},{y+7} {x-7},{y}" fill="white" stroke="#52728f" stroke-width="2"/>')
  if label:
   x,y,text=label;self.edges.append(f'<text x="{x}" y="{y}" class="note">{escape(text)}</text>')
 def save(self,name):
  y=self.h-75
  legend=[f'<path d="M40 {y} H130" stroke="#294d6c" stroke-width="2"/><circle cx="130" cy="{y}" r="5" fill="#294d6c"/><text x="145" y="{y+5}" class="note">Identifying: parent key is part of child PK</text>',f'<path d="M690 {y} H780" stroke="#294d6c" stroke-width="2" stroke-dasharray="8 5"/><circle cx="780" cy="{y}" r="5" fill="#294d6c"/><text x="795" y="{y+5}" class="note">Non-identifying: parent key is a non-key FK</text>',f'<text x="40" y="{y+35}" class="note">Dot at child: 0..many; Z: 0..1. Hollow diamond at parent: optional parent. Rounded entity: identity-dependent.</text>']
  (OUT/name).write_text('\n'.join(self.top+self.edges+self.nodes+legend+['</svg>']))
d=Diagram('Campus academic model · IDEF1X','Key-based view. UUID keys are abbreviated as id. Infrastructure and user identity appear on sheet 2.',1500,1510)
d.entity('department',40,120,['PK id'],['AK code','name, active'])
d.entity('course',560,120,['PK id'],['FK department_id','AK code','name, description','credits, active'])
d.entity('academic_term',1110,120,['PK id'],['AK code','name, starts_on, ends_on','enrollment_opens_at','enrollment_closes_at'])
d.entity('academic_class',40,390,['PK id'],['FK department_id','AK code','name, entry_year'])
d.entity('teacher_profile',1110,420,['PK/FK user_id'],['FK department_id','number_cipher','AK number_lookup'],True)
d.entity('student_profile',40,700,['PK/FK user_id'],['FK class_id','number_cipher','AK number_lookup','status'],True)
d.entity('course_offering',560,450,['PK id'],['FK course_id, term_id','FK teacher_id','section, capacity','status, version','AK course_id,term_id,section'])
d.entity('offering_meeting',1110,760,['PK/FK offering_id','PK ordinal'],['weekday','start_period, end_period','room'],True)
d.entity('enrollment',560,880,['PK id'],['FK (offering_id, course_id,','    term_id) [composite]','FK student_id','status, created_at, updated_at','AK student_id,course_id,term_id'])
d.entity('grade',560,1200,['PK/FK enrollment_id'],['score, version, published_at','FK updated_by -> app_user','updated_at'],True)
d.entity('grade_revision',1110,1200,['PK id'],['FK enrollment_id','FK corrected_by -> app_user','old_score, new_score','reason, created_at'])
d.edge([(370,200),(560,200)])
d.edge([(205,261),(205,390)])
d.edge([(205,555),(205,700)])
d.edge([(725,309),(725,450)])
d.edge([(1275,309),(1275,350),(1000,350),(1000,410),(790,410),(790,450)])
d.edge([(1110,505),(990,505),(990,540),(890,540)])
d.edge([(890,620),(1000,620),(1000,810),(1110,810)],True)
d.edge([(725,663),(725,880)])
d.edge([(370,805),(450,805),(450,970),(560,970)])
d.edge([(725,1093),(725,1200)],True,True)
d.edge([(890,1290),(1110,1290)])
d.nodes += ['<text x="40" y="1020" class="note">User/profile identifying relationships</text>','<text x="40" y="1045" class="note">and department/teacher link: sheet 2.</text>','<text x="40" y="1100" class="note">Offering has alternate key</text>','<text x="40" y="1125" class="note">(id, course_id, term_id) for the</text>','<text x="40" y="1150" class="note">composite enrollment foreign key.</text>']
d.save('academic-idef1x.svg')
d=Diagram('Identity, privacy and infrastructure · IDEF1X','Only declared foreign keys are drawn. Audit references intentionally survive account retention changes.',1500,1410)
d.entity('app_user',560,150,['PK id'],['AK login_name','role, enabled','must_change_password','auth_version, password_hash','name_cipher, email_cipher','AK email_lookup','phone_cipher, created_at'])
d.entity('student_profile',40,150,['PK/FK user_id'],['FK class_id (sheet 1)','number_cipher','AK number_lookup','status'],True)
d.entity('teacher_profile',1110,150,['PK/FK user_id'],['FK department_id','number_cipher','AK number_lookup'],True)
d.entity('department (reference)',1110,440,['PK id'],['See academic sheet'])
d.entity('privacy_request',560,610,['PK id'],['FK user_id','type, details_cipher','status, response_cipher','FK handled_by (nullable)','created_at, updated_at'])
d.entity('grade (reference)',40,610,['PK/FK enrollment_id'],['FK updated_by -> app_user','See academic sheet'],True)
d.entity('grade_revision (reference)',1110,680,['PK id'],['FK corrected_by -> app_user','See academic sheet'])
d.entity('audit_event',40,1000,['PK id (identity)'],['actor_id (UUID; no FK)','action, resource_type','resource_id, outcome','created_at'])
d.entity('spring_session',560,1000,['PK primary_id'],['AK session_id','creation_time, last_access_time','max_inactive_interval','expiry_time, principal_name'])
d.entity('spring_session_attributes',1110,1000,['PK/FK session_primary_id','PK attribute_name'],['attribute_bytes (BYTEA)'],True)
d.entity('rate_bucket',40,380,['PK bucket_key','PK window_start'],['hits'])
d.edge([(560,240),(370,240)],True,True)
d.edge([(890,240),(1110,240)],True,True)
d.edge([(1275,440),(1275,315)])
d.edge([(690,411),(690,610)],label=(700,530,'request owner'))
d.edge([(840,411),(840,520),(980,520),(980,750),(890,750)],optional=True,label=(995,585,'handler'))
d.edge([(560,360),(450,360),(450,665),(370,665)])
d.edge([(890,360),(1030,360),(1030,740),(1110,740)])
d.edge([(890,1080),(1110,1080)],True)
d.nodes += ['<text x="560" y="920" class="note">Session principal_name is a UUID string, without an SQL FK.</text>','<text x="560" y="945" class="note">Audit actor/resource IDs are references, not foreign keys.</text>']
d.save('identity-idef1x.svg')
print('Generated two editable IDEF1X SVG sheets.')
