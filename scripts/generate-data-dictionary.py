#!/usr/bin/env python3
"""Generate a reviewable field dictionary from executable migration SQL."""
from pathlib import Path
import re
ROOT=Path(__file__).resolve().parents[1]
text='\n'.join((ROOT/'backend/src/main/resources/db/migration/common'/name).read_text() for name in ['V1__campus.sql','V2__sessions.sql'])
meanings={'app_user':'身份账号与加密联系资料','department':'院系基础目录','academic_class':'行政班与入学年','student_profile':'学生学籍档案','teacher_profile':'教师任职档案','academic_term':'学期与选课窗口','course':'课程目录与学分','course_offering':'课程在某学期的授课班','offering_meeting':'授课班每周上课节次','enrollment':'学生同学期课程选退记录','grade':'选课对应的当前成绩','grade_revision':'已发布成绩更正历史','privacy_request':'个人资料更正/删除申请及处理','audit_event':'不含直接个人字段的操作审计','rate_bucket':'固定窗口限流计数','spring_session':'服务端会话元数据','spring_session_attributes':'序列化的会话属性'}
labels={'id':'记录标识','user_id':'账号主键/所属用户','login_name':'不区分大小写的登录代号','role':'唯一业务角色','enabled':'账号是否可用','must_change_password':'初始/重置密码必须修改','auth_version':'撤销会话版本','password_hash':'带算法版本的密码哈希','name_cipher':'姓名 AES-GCM 密文','email_cipher':'规范化邮箱 AES-GCM 密文','email_lookup':'邮箱 HMAC 唯一索引','phone_cipher':'可选电话 AES-GCM 密文','created_at':'创建瞬时','updated_at':'最后修改瞬时','code':'规范化业务代码','name':'目录显示名称','active':'是否可用于新业务','department_id':'所属院系','entry_year':'入学年','class_id':'行政班','number_cipher':'学号或工号 AES-GCM 密文','number_lookup':'学号或工号 HMAC 唯一索引','status':'业务状态，取值见 CHECK','starts_on':'学期开始日期','ends_on':'学期结束日期','enrollment_opens_at':'选课窗口开始（包含）','enrollment_closes_at':'选课窗口结束（不包含）','description':'课程简介','credits':'课程学分','course_id':'课程引用','term_id':'学期引用','teacher_id':'教师档案引用','section':'同课程学期内的教学班代号','capacity':'容量上限','version':'乐观并发版本','offering_id':'授课班引用','ordinal':'同授课班内的课表项序号','weekday':'周一=1 至周日=7','start_period':'开始节次（包含）','end_period':'结束节次（包含）','room':'规范化教室文本','student_id':'学生档案引用','enrollment_id':'选课记录引用/成绩主键','score':'当前成绩，0–100','published_at':'成绩发布时间；空表示草稿','updated_by':'最后评分/发布/更正账号','old_score':'更正前分数','new_score':'更正后分数','reason':'学业更正原因，按权限读取','corrected_by':'更正操作账号','type':'隐私请求类型','details_cipher':'请求详情 AES-GCM 密文','response_cipher':'处理回复 AES-GCM 密文','handled_by':'处理管理员；未处理时为空','actor_id':'操作主体 UUID；可空，无 FK','action':'审计动作代码','resource_type':'对象类型','resource_id':'对象标识文本','outcome':'操作结果','bucket_key':'限流用途和标识 HMAC','window_start':'UTC 秒级固定窗口起点','hits':'本窗口已计数次数','primary_id':'会话内部主键','session_id':'会话标识','creation_time':'会话创建毫秒时间','last_access_time':'会话最后访问毫秒时间','max_inactive_interval':'最大闲置秒数','expiry_time':'过期毫秒时间','principal_name':'账号 UUID 字符串；无 FK','session_primary_id':'所属会话内部主键','attribute_name':'会话属性键','attribute_bytes':'序列化会话属性；不恢复活跃会话数据'}
def split(s):
 result=[];start=depth=0;quoted=False
 for i,c in enumerate(s):
  if c=="'":quoted=not quoted
  if not quoted:
   if c=='(':depth+=1
   elif c==')':depth-=1
   elif c==',' and depth==0:result.append(s[start:i].strip());start=i+1
 result.append(s[start:].strip());return result
out=['# 数据字典与 IDEF1X 模型','', '执行依据：`backend/src/main/resources/db/migration/common/V1__campus.sql` 和 `V2__sessions.sql`。字段表由 `scripts/generate-data-dictionary.py` 从 SQL 生成；完整 FK/UNIQUE/CHECK 定义以迁移文件为准。','', '## 模型图','', '![数据库总图](diagrams/schema-idef1x.png)\n\n[总图 SVG](diagrams/schema-idef1x.svg) · 总图保留主键、外键和部分属性，分图列出完整字段。\n\n![教务模型](diagrams/academic-idef1x.png)','', '![身份与基础设施模型](diagrams/identity-idef1x.png)','', '[教务可编辑 SVG](diagrams/academic-idef1x.svg) · [身份可编辑 SVG](diagrams/identity-idef1x.svg)','', '采用 [FIPS 184 IDEF1X](https://nvlpubs.nist.gov/nistpubs/Legacy/FIPS/fipspub184.pdf) 的标识关系、主键迁移和子端基数表达。实线为标识关系，虚线为非标识关系；圆点位于子端，默认 0..N，Z 为 0..1；空心菱形表示可选父记录。圆角实体的主键依赖父实体。两张分图中同名实体指向同一张表。上半区为主键，FK 为外键，AK 编号相同的列共同构成一个候选键。','', '学生/教师档案的 user_id、成绩 enrollment_id、课表 offering_id 和会话属性 session_primary_id 体现标识依赖。其余大部分业务实体使用独立 UUID 主键。enrollment 的三个课程引用字段共同指向 course_offering 的复合候选键，防止跨课程/学期错配。','', 'audit_event.actor_id、resource_id 和 spring_session.principal_name 故意不建立 SQL 外键；图中没有把它们误画成受约束关系。角色与档案类型的一致性由服务层校验。','', '## 规范化、索引与保护','', '院系、班级、课程、开课、选课、成绩分离，避免把课程描述或学生姓名重复存入每次选课。课程历史身份字段被业务层冻结。enrollment 冗余 course_id/term_id 用于唯一性约束，并由复合 FK 保证与授课班一致。','', '额外索引覆盖开课的学期/教师、选课的班级状态/学生、审计时间及会话过期/主体。HMAC 索引可做唯一性判断，不能支持姓名或邮箱的模糊检索。','', '成绩、关系 UUID、登录代号和时间等元数据仍为数据库明文。个人资料密文字段和 HMAC 的边界见安全文档。数据库没有自动学籍擦除或级联业务删除。','']
for match in re.finditer(r'CREATE TABLE\s+(\w+)\s*\((.*?)\);',text,re.S|re.I):
 table,body=match.groups();table=table.lower();out += [f'## {table} — {meanings[table]}','', '| 字段 | SQL 类型及列约束 | 含义 |','| --- | --- | --- |']
 constraints=[]
 for item in split(body):
  if re.match(r'^(PRIMARY|FOREIGN|UNIQUE|CHECK|CONSTRAINT)\b',item,re.I):constraints.append(' '.join(item.split()));continue
  field,definition=item.split(None,1);field=field.lower();definition=' '.join(definition.split())
  out.append(f'| `{field}` | `{definition}` | {labels.get(field,field)} |')
 out.append('')
 if constraints:out+=['表级约束：','']+['- `'+x+'`' for x in constraints]+['']
(ROOT/'docs/02-data-model.md').write_text('\n'.join(out)+'\n')
print('Generated data dictionary from SQL.')
