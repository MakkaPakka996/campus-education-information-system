# 数据字典与 IDEF1X 模型

执行依据：`backend/src/main/resources/db/migration/common/V1__campus.sql` 和 `V2__sessions.sql`。字段表由 `scripts/generate-data-dictionary.py` 从 SQL 生成；完整 FK/UNIQUE/CHECK 定义以迁移文件为准。

## 模型图

![数据库总图](diagrams/schema-idef1x.png)

[总图 SVG](diagrams/schema-idef1x.svg) · 总图保留主键、外键和部分属性，分图列出完整字段。

![教务模型](diagrams/academic-idef1x.png)

![身份与基础设施模型](diagrams/identity-idef1x.png)

[教务可编辑 SVG](diagrams/academic-idef1x.svg) · [身份可编辑 SVG](diagrams/identity-idef1x.svg)

采用 [FIPS 184 IDEF1X](https://nvlpubs.nist.gov/nistpubs/Legacy/FIPS/fipspub184.pdf) 的标识关系、主键迁移和子端基数表达。实线为标识关系，虚线为非标识关系；圆点位于子端，默认 0..N，Z 为 0..1；空心菱形表示可选父记录。圆角实体的主键依赖父实体。两张分图中同名实体指向同一张表。上半区为主键，FK 为外键，AK 编号相同的列共同构成一个候选键。

学生/教师档案的 user_id、成绩 enrollment_id、课表 offering_id 和会话属性 session_primary_id 体现标识依赖。其余大部分业务实体使用独立 UUID 主键。enrollment 的三个课程引用字段共同指向 course_offering 的复合候选键，防止跨课程/学期错配。

audit_event.actor_id、resource_id 和 spring_session.principal_name 故意不建立 SQL 外键；图中没有把它们误画成受约束关系。角色与档案类型的一致性由服务层校验。

## 规范化、索引与保护

院系、班级、课程、开课、选课、成绩分离，避免把课程描述或学生姓名重复存入每次选课。课程历史身份字段被业务层冻结。enrollment 冗余 course_id/term_id 用于唯一性约束，并由复合 FK 保证与授课班一致。

额外索引覆盖开课的学期/教师、选课的班级状态/学生、审计时间及会话过期/主体。HMAC 索引可做唯一性判断，不能支持姓名或邮箱的模糊检索。

成绩、关系 UUID、登录代号和时间等元数据仍为数据库明文。个人资料密文字段和 HMAC 的边界见安全文档。数据库没有自动学籍擦除或级联业务删除。

## app_user — 身份账号与加密联系资料

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `login_name` | `VARCHAR(64) NOT NULL UNIQUE` | 不区分大小写的登录代号 |
| `role` | `VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN','REGISTRAR','TEACHER','STUDENT'))` | 唯一业务角色 |
| `enabled` | `BOOLEAN NOT NULL DEFAULT TRUE` | 账号是否可用 |
| `must_change_password` | `BOOLEAN NOT NULL DEFAULT TRUE` | 初始/重置密码必须修改 |
| `auth_version` | `BIGINT NOT NULL DEFAULT 0` | 撤销会话版本 |
| `password_hash` | `VARCHAR(512) NOT NULL` | 带算法版本的密码哈希 |
| `name_cipher` | `TEXT NOT NULL` | 姓名 AES-GCM 密文 |
| `email_cipher` | `TEXT NOT NULL` | 规范化邮箱 AES-GCM 密文 |
| `email_lookup` | `VARCHAR(64) NOT NULL UNIQUE` | 邮箱 HMAC 唯一索引 |
| `phone_cipher` | `TEXT` | 可选电话 AES-GCM 密文 |
| `created_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 创建瞬时 |

## department — 院系基础目录

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `code` | `VARCHAR(32) NOT NULL UNIQUE` | 规范化业务代码 |
| `name` | `VARCHAR(100) NOT NULL` | 目录显示名称 |
| `active` | `BOOLEAN NOT NULL DEFAULT TRUE` | 是否可用于新业务 |

## academic_class — 行政班与入学年

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `department_id` | `UUID NOT NULL REFERENCES department(id)` | 所属院系 |
| `code` | `VARCHAR(32) NOT NULL UNIQUE` | 规范化业务代码 |
| `name` | `VARCHAR(100) NOT NULL` | 目录显示名称 |
| `entry_year` | `INTEGER NOT NULL CHECK (entry_year BETWEEN 2000 AND 2100)` | 入学年 |

## student_profile — 学生学籍档案

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `user_id` | `UUID PRIMARY KEY REFERENCES app_user(id)` | 账号主键/所属用户 |
| `class_id` | `UUID NOT NULL REFERENCES academic_class(id)` | 行政班 |
| `number_cipher` | `TEXT NOT NULL` | 学号或工号 AES-GCM 密文 |
| `number_lookup` | `VARCHAR(64) NOT NULL UNIQUE` | 学号或工号 HMAC 唯一索引 |
| `status` | `VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','GRADUATED','SUSPENDED'))` | 业务状态，取值见 CHECK |

## teacher_profile — 教师任职档案

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `user_id` | `UUID PRIMARY KEY REFERENCES app_user(id)` | 账号主键/所属用户 |
| `department_id` | `UUID NOT NULL REFERENCES department(id)` | 所属院系 |
| `number_cipher` | `TEXT NOT NULL` | 学号或工号 AES-GCM 密文 |
| `number_lookup` | `VARCHAR(64) NOT NULL UNIQUE` | 学号或工号 HMAC 唯一索引 |

## academic_term — 学期与选课窗口

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `code` | `VARCHAR(32) NOT NULL UNIQUE` | 规范化业务代码 |
| `name` | `VARCHAR(100) NOT NULL` | 目录显示名称 |
| `starts_on` | `DATE NOT NULL` | 学期开始日期 |
| `ends_on` | `DATE NOT NULL` | 学期结束日期 |
| `enrollment_opens_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 选课窗口开始（包含） |
| `enrollment_closes_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 选课窗口结束（不包含） |

表级约束：

- `CHECK (ends_on > starts_on)`
- `CHECK (enrollment_closes_at > enrollment_opens_at)`

## course — 课程目录与学分

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `department_id` | `UUID NOT NULL REFERENCES department(id)` | 所属院系 |
| `code` | `VARCHAR(32) NOT NULL UNIQUE` | 规范化业务代码 |
| `name` | `VARCHAR(150) NOT NULL` | 目录显示名称 |
| `description` | `VARCHAR(4000) NOT NULL` | 课程简介 |
| `credits` | `DECIMAL(4,1) NOT NULL CHECK (credits BETWEEN 0.5 AND 30)` | 课程学分 |
| `active` | `BOOLEAN NOT NULL DEFAULT TRUE` | 是否可用于新业务 |

## course_offering — 课程在某学期的授课班

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `course_id` | `UUID NOT NULL REFERENCES course(id)` | 课程引用 |
| `term_id` | `UUID NOT NULL REFERENCES academic_term(id)` | 学期引用 |
| `teacher_id` | `UUID NOT NULL REFERENCES teacher_profile(user_id)` | 教师档案引用 |
| `section` | `VARCHAR(32) NOT NULL` | 同课程学期内的教学班代号 |
| `capacity` | `INTEGER NOT NULL CHECK (capacity BETWEEN 1 AND 1000)` | 容量上限 |
| `status` | `VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT','OPEN','CLOSED','ARCHIVED'))` | 业务状态，取值见 CHECK |
| `version` | `INTEGER NOT NULL DEFAULT 0` | 乐观并发版本 |

表级约束：

- `UNIQUE (course_id,term_id,section)`
- `UNIQUE (id,course_id,term_id)`

## offering_meeting — 授课班每周上课节次

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `offering_id` | `UUID NOT NULL REFERENCES course_offering(id)` | 授课班引用 |
| `ordinal` | `INTEGER NOT NULL` | 同授课班内的课表项序号 |
| `weekday` | `INTEGER NOT NULL CHECK (weekday BETWEEN 1 AND 7)` | 周一=1 至周日=7 |
| `start_period` | `INTEGER NOT NULL CHECK (start_period BETWEEN 1 AND 12)` | 开始节次（包含） |
| `end_period` | `INTEGER NOT NULL CHECK (end_period BETWEEN 1 AND 12)` | 结束节次（包含） |
| `room` | `VARCHAR(80) NOT NULL` | 规范化教室文本 |

表级约束：

- `PRIMARY KEY (offering_id,ordinal)`
- `CHECK (end_period >= start_period)`

## enrollment — 学生同学期课程选退记录

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `offering_id` | `UUID NOT NULL` | 授课班引用 |
| `course_id` | `UUID NOT NULL` | 课程引用 |
| `term_id` | `UUID NOT NULL` | 学期引用 |
| `student_id` | `UUID NOT NULL REFERENCES student_profile(user_id)` | 学生档案引用 |
| `status` | `VARCHAR(16) NOT NULL CHECK (status IN ('ENROLLED','DROPPED'))` | 业务状态，取值见 CHECK |
| `created_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 创建瞬时 |
| `updated_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 最后修改瞬时 |

表级约束：

- `FOREIGN KEY (offering_id,course_id,term_id) REFERENCES course_offering(id,course_id,term_id)`
- `UNIQUE (student_id,course_id,term_id)`

## grade — 选课对应的当前成绩

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `enrollment_id` | `UUID PRIMARY KEY REFERENCES enrollment(id)` | 选课记录引用/成绩主键 |
| `score` | `DECIMAL(5,2) NOT NULL CHECK (score BETWEEN 0 AND 100)` | 当前成绩，0–100 |
| `version` | `INTEGER NOT NULL DEFAULT 0` | 乐观并发版本 |
| `published_at` | `TIMESTAMP WITH TIME ZONE` | 成绩发布时间；空表示草稿 |
| `updated_by` | `UUID NOT NULL REFERENCES app_user(id)` | 最后评分/发布/更正账号 |
| `updated_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 最后修改瞬时 |

## grade_revision — 已发布成绩更正历史

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `enrollment_id` | `UUID NOT NULL REFERENCES grade(enrollment_id)` | 选课记录引用/成绩主键 |
| `old_score` | `DECIMAL(5,2) NOT NULL CHECK (old_score BETWEEN 0 AND 100)` | 更正前分数 |
| `new_score` | `DECIMAL(5,2) NOT NULL CHECK (new_score BETWEEN 0 AND 100)` | 更正后分数 |
| `reason` | `VARCHAR(1000) NOT NULL` | 学业更正原因，按权限读取 |
| `corrected_by` | `UUID NOT NULL REFERENCES app_user(id)` | 更正操作账号 |
| `created_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 创建瞬时 |

## privacy_request — 个人资料更正/删除申请及处理

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `UUID PRIMARY KEY` | 记录标识 |
| `user_id` | `UUID NOT NULL REFERENCES app_user(id)` | 账号主键/所属用户 |
| `type` | `VARCHAR(16) NOT NULL CHECK (type IN ('CORRECTION','ERASURE'))` | 隐私请求类型 |
| `details_cipher` | `TEXT NOT NULL` | 请求详情 AES-GCM 密文 |
| `status` | `VARCHAR(16) NOT NULL CHECK (status IN ('OPEN','FULFILLED','REJECTED'))` | 业务状态，取值见 CHECK |
| `response_cipher` | `TEXT` | 处理回复 AES-GCM 密文 |
| `handled_by` | `UUID REFERENCES app_user(id)` | 处理管理员；未处理时为空 |
| `created_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 创建瞬时 |
| `updated_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 最后修改瞬时 |

## audit_event — 不含直接个人字段的操作审计

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY` | 记录标识 |
| `actor_id` | `UUID` | 操作主体 UUID；可空，无 FK |
| `action` | `VARCHAR(80) NOT NULL` | 审计动作代码 |
| `resource_type` | `VARCHAR(30) NOT NULL` | 对象类型 |
| `resource_id` | `VARCHAR(80)` | 对象标识文本 |
| `outcome` | `VARCHAR(16) NOT NULL` | 操作结果 |
| `created_at` | `TIMESTAMP WITH TIME ZONE NOT NULL` | 创建瞬时 |

## rate_bucket — 固定窗口限流计数

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `bucket_key` | `VARCHAR(64) NOT NULL` | 限流用途和标识 HMAC |
| `window_start` | `BIGINT NOT NULL` | UTC 秒级固定窗口起点 |
| `hits` | `INTEGER NOT NULL CHECK (hits > 0)` | 本窗口已计数次数 |

表级约束：

- `PRIMARY KEY (bucket_key,window_start)`

## spring_session — 服务端会话元数据

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `primary_id` | `CHAR(36) NOT NULL PRIMARY KEY` | 会话内部主键 |
| `session_id` | `CHAR(36) NOT NULL` | 会话标识 |
| `creation_time` | `BIGINT NOT NULL` | 会话创建毫秒时间 |
| `last_access_time` | `BIGINT NOT NULL` | 会话最后访问毫秒时间 |
| `max_inactive_interval` | `INT NOT NULL` | 最大闲置秒数 |
| `expiry_time` | `BIGINT NOT NULL` | 过期毫秒时间 |
| `principal_name` | `VARCHAR(100)` | 账号 UUID 字符串；无 FK |

## spring_session_attributes — 序列化的会话属性

| 字段 | SQL 类型及列约束 | 含义 |
| --- | --- | --- |
| `session_primary_id` | `CHAR(36) NOT NULL` | 所属会话内部主键 |
| `attribute_name` | `VARCHAR(200) NOT NULL` | 会话属性键 |
| `attribute_bytes` | `BYTEA NOT NULL` | 序列化会话属性；不恢复活跃会话数据 |

表级约束：

- `PRIMARY KEY (SESSION_PRIMARY_ID,ATTRIBUTE_NAME)`
- `FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION(PRIMARY_ID) ON DELETE CASCADE`

