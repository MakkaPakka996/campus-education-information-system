# 中英文对照汇报稿


建议主汇报 10-12 分钟，新增部分重点使用第 10-13 页。每页英文为可以直接讲的内容，中文帮助理解，操作提示用于切换软件。签字版英文报告另保持 5 页。


## 第 1 页 / Slide 1. Thesis progress and the current release

**English**

My thesis concerns the backend of an educational institution information system with personal data protection. I will relate the database and API work to my individual plan, then explain the dynamic field masking extension requested for this stage. The complete Spring Boot backend now runs locally and on the shared HTTPS server. The examples use synthetic data. I will show how the same stored record produces different responses for authorized viewers.

**中文对照**

我的论文任务是实现带个人数据保护的教育机构信息系统后端。我先结合任务书说明数据库和 API，再重点汇报老师提出的动态脱敏。现在运行的是完整 Spring Boot 后端，本机和共享 HTTPS 服务器都已更新。演示使用合成数据。我会通过同一条记录，展示不同查看者获得不同字段投影，而数据库原有密文保持不变。

**屏幕操作 / Show**

Keep the cover visible. Open the remote Swagger in a separate tab and keep private account files off the projector.

**出处 / Sources**
- Individual Work Plan, sections 1.1 and 1.2
- README.md
- docs/test-results/remote-data-masking-deployment.json

## 第 2 页 / Slide 2. Database model in IDEF1X

**English**

The application and session migrations define 17 tables with 108 columns and 19 declared foreign keys. Flyway adds one framework metadata table, giving 18 public tables in the actual catalog. The overview selects key attributes for readability. In IDEF1X the key compartment appears above the divider. Solid and dashed relationships distinguish identifying and non-identifying references. The enrollment offering, course and term columns participate in one composite foreign key. Audit identifiers are opaque references rather than declared foreign keys.

**中文对照**

业务与会话迁移包含 17 张表、108 个字段和 19 个已声明外键。加上 Flyway 的迁移历史表，实际 public 中共 18 张表。投影图为了可读性只选择关键字段，完整打印图放在报告中。IDEF1X 中主键位于分隔线上方，实线和虚线区分标识与非标识关系。选课表中的开课、课程和学期三列组成一个复合外键，不能说成三个独立外键。审计中的标识符没有被虚构成 SQL 外键。

**屏幕操作 / Show**

Point to app_user, student_profile, enrollment and grade. Open Navicat: campus > public > Tables. Show flyway_schema_history separately.

**出处 / Sources**
- backend/src/main/resources/db/migration/common/V1__campus.sql
- backend/src/main/resources/db/migration/common/V2__sessions.sql
- Figures/D13-All-Tables-IDEF1X-Portrait.pdf

## 第 3 页 / Slide 3. PostgreSQL implementation and stored relationships

**English**

The database links the authenticated student to an enrollment, the enrollment to its offering and current grade, and each correction to the same enrollment. The unique enrollment key prevents duplicate participation in the same course and term. PostgreSQL also checks foreign keys and score ranges. In Navicat I can follow grade.enrollment_id to enrollment.id, then enrollment.course_id to course.code. The revision table retains old and new scores separately from the current grade.

**中文对照**

实际数据库把学生、选课、当前成绩和更正历史连接起来。唯一约束防止同一学生在同一课程和学期重复选课，外键和成绩范围 CHECK 则由 PostgreSQL 执行。打开 Navicat 时，先用 grade.enrollment_id 找 enrollment.id，再通过 enrollment.course_id 找课程编码。当前成绩在 grade，修改前后分数和原因在 grade_revision，两者不能混为一张表。

**屏幕操作 / Show**

Run the first two blocks in Database-Inspection.sql. Show keys and constraints using Navicat Design Table.

**出处 / Sources**
- backend/src/main/resources/db/migration/common/V1__campus.sql
- backend/src/main/java/edu/bsu/campus/Grades.java:96
- Database-Inspection.sql

## 第 4 页 / Slide 4. Web server API design

**English**

Stage 6 explicitly requires the design of the web server API and business logic. The current OpenAPI document contains 44 paths. The API separates authentication, academic administration, enrollment and grades, and personal data requests. It uses versioned paths, validated input and structured errors. This release adds the administrator account-detail endpoint and disclosure/purpose parameters on nine GET paths. Existing record permissions still apply to every request.

**中文对照**

任务书第六阶段明确要求 Web 服务器 API 和业务逻辑设计。当前 OpenAPI 有 44 个路径，不应把路径数说成 HTTP 操作数。接口按认证、教务、选课成绩和个人数据请求组织，统一使用版本前缀、参数校验与结构化错误。本阶段新增管理员账号详情，并在九个 GET 路径上加入 disclosure 和 purpose。增加参数没有扩大原来的角色和记录访问范围。

**屏幕操作 / Show**

Show the Swagger groups and GET /api/v1/admin/users/{id}. Expand disclosure, purpose and dataVisibility in the schema.

**出处 / Sources**
- Individual Work Plan, Stage 6: 01.09.26-30.10.26
- docs/openapi.json
- backend/src/main/java/edu/bsu/campus/AuthController.java:121

## 第 5 页 / Slide 5. Business logic and transaction boundaries

**English**

The services decide whether a requested academic change is valid. Enrollment requires an active student, an open time window, capacity and a conflict-free timetable. Draft grading requires the assigned teacher or administrator and a CLOSED offering. Publication checks every enrolled student before updating results, so a missing grade cannot produce a partial class publication. A published correction requires a reason and the current version. Transactions combine the accepted change with its audit and revision records.

**中文对照**

业务逻辑不是单纯增删改查。选课要检查学生状态、时间窗口、容量与时间冲突；录入草稿要求课程已关闭选课且操作者有评分权限；发布前必须检查全班每个在读学生都有成绩，避免只发布一部分；已发布成绩的更正则必须提供原因和当前版本。被接受的业务写入、审计和更正历史放在同一事务中。

**屏幕操作 / Show**

Explain the conditions in the table. Use the report Section 4 if the supervisor asks for publication/correction branches.

**出处 / Sources**
- backend/src/main/java/edu/bsu/campus/Enrollments.java:24
- backend/src/main/java/edu/bsu/campus/Grades.java:35
- backend/src/main/java/edu/bsu/campus/Grades.java:72
- backend/src/main/java/edu/bsu/campus/Grades.java:96

## 第 6 页 / Slide 6. Programming of backend application

**English**

Stage 7 requires a working server. A request enters the security filters and controller, reaches a business service, and accesses PostgreSQL through bound JDBC operations. Accounts manages identities and personal fields, Catalog manages academic references, Enrollments and Grades enforce academic workflows, and PrivacyService handles personal requests. The new DataMasking service computes field visibility for response construction. It works after access checks and before returning JSON. Migration runs separately under edu_owner while the server uses edu_app.

**中文对照**

第七阶段要求能够运行的服务器程序。请求经过安全过滤器和 Controller 后进入业务服务，通过绑定参数的 JDBC 访问 PostgreSQL。Accounts 管账号与个人字段，Catalog 管教务基础数据，Enrollments 和 Grades 执行业务规则，PrivacyService 管个人请求。新增 DataMasking 在响应构造时决定字段可见性。数据库迁移使用 edu_owner，正常服务使用 edu_app，这是数据库层权限与应用层业务身份之间的区别。

**屏幕操作 / Show**

In IDEA open StudyController.myGrades, Grades.studentGrades, then DataMasking.View.visibility. The server is already running.

**出处 / Sources**
- Individual Work Plan, Stage 7: 01.11.26-28.02.27
- backend/src/main/java/edu/bsu/campus/StudyController.java:71
- backend/src/main/java/edu/bsu/campus/Grades.java:126
- backend/src/main/java/edu/bsu/campus/DataMasking.java:71

## 第 7 页 / Slide 7. A traceable academic query

**English**

The verified remote SEC101 example has a published score of 90 and version 2, with one recorded correction. I first log in as the student and call GET /api/v1/me/grades. The controller derives the student ID from the session, and the grade service filters for active enrollment and published results. I then use the returned enrollmentId to locate the same row in Navicat. A transcript read creates an audit event and leaves enrollment and grade unchanged. The displayed value is an observed synthetic record, not a required value for every account.

**中文对照**

刚才重新读取的远程 SEC101 合成记录是已发布 90 分、版本 2，有一条更正历史。我先用学生登录调用 GET /api/v1/me/grades，再用返回的 enrollmentId 到 Navicat 找同一行。Controller 从会话取学生 ID，服务只返回在读且已经发布的成绩。读取会增加 TRANSCRIPT_READ 审计，但不会改选课或成绩。90 分是这条已验证记录的值，不应说所有学生都必须得到 90 分。

**屏幕操作 / Show**

Use Swagger GET /me/grades, then match the returned enrollmentId in grade/enrollment. Use Observed-Example.json only for the verified remote example.

**出处 / Sources**
- Observed-Example.json
- backend/src/main/java/edu/bsu/campus/StudyController.java:71
- backend/src/main/java/edu/bsu/campus/Grades.java:126

## 第 8 页 / Slide 8. Encryption and stored personal information

**English**

The database stores encrypted name, email, phone and student or teacher number fields. The application uses AES-256-GCM with the record and field as authenticated context. A separate HMAC lookup supports equality or uniqueness checks without storing the original email as a lookup key. Passwords are salted PBKDF2 hashes and cannot be viewed as plaintext passwords. Navicat therefore shows ciphertext or hashes. Dynamic masking addresses the later response step, after an authorized service has decrypted the personal fields.

**中文对照**

数据库保存姓名、邮箱、电话和学号或工号的加密字段，应用使用 AES-256-GCM，并把记录与字段作为认证上下文。需要相等比较的位置使用独立 HMAC lookup。密码保存为加盐 PBKDF2 哈希，不存在从数据库直接查看原始密码的正常功能。Navicat 里看到密文或哈希属于存储保护；动态脱敏则是在合法服务读取并解密后，进一步决定 JSON 展示多少内容。

**屏幕操作 / Show**

Show app_user.name_cipher/email_cipher and student_profile.number_cipher. Never project keys, passwords or entire private account files.

**出处 / Sources**
- backend/src/main/java/edu/bsu/campus/Crypto.java
- backend/src/main/java/edu/bsu/campus/Accounts.java:69
- backend/src/main/java/edu/bsu/campus/SecurityConfig.java

## 第 9 页 / Slide 9. Application and DBMS controls

**English**

The application checks the logged-in role, record ownership and workflow state. PostgreSQL enforces declared constraints and restricts the runtime account. The application account cannot edit or delete history rows, although database owners remain privileged. Backup recovery was validated in an isolated database, including nine selected table comparisons and a fresh application login. The remote release performed a separate fourteen-table before/after comparison. These experiments answer different questions and should not be combined into one restore count.

**中文对照**

应用负责登录角色、记录归属与业务状态；PostgreSQL 负责约束和运行账号权限。edu_app 不能修改或删除历史行，但数据库所有者仍然有更高权限。隔离库的备份恢复实验比较九张选定表，并用恢复后的应用重新登录读取加密资料；本次远程升级另比较十四张业务和迁移表，确认升级未改业务数据。九张恢复比较与十四张升级比较是不同实验，不能混成一个指标。

**屏幕操作 / Show**

Show V3 runtime grants and the two separate evidence files. Keep the distinction between DBMS privileges and the four application roles clear.

**出处 / Sources**
- backend/src/main/resources/db/migration/postgresql/V3__runtime_privileges.sql
- docs/test-results/data-masking-postgres/postgres-restore.json
- docs/test-results/remote-data-masking-deployment.json

## 第 10 页 / Slide 10. Dynamic masking by viewer and business scope

**English**

This release implements dynamic field masking in the Java application. The same stored account can produce FULL for its owner and MASKED for an administrator performing an ordinary read. A registrar sees full fields within authorized academic work. An assigned teacher sees the teaching fields needed for the authorized roster and gradebook. Users who lack access still receive 403. The result includes dataVisibility. UUIDs, relationships and grades keep their business meaning. SQL Server native MASKED WITH and direct SQL role-dependent masking are outside this release.

**中文对照**

本阶段已经实现 Java 应用层动态字段脱敏。同一条账号记录，本人读取是 FULL，管理员日常查看其他人是 MASKED；教务在已授权的教务业务中看到完整字段，任课教师只能在自己授课的名单与成绩册范围看教学所需字段。无权访问记录的人仍返回 403。响应带 dataVisibility，UUID、关联关系与成绩仍用于正常业务。本阶段不是 SQL Server 的 MASKED WITH，也没有实现 Navicat 直接查询时按数据库账号动态显示掩码。

**屏幕操作 / Show**

Point to the policy matrix, then compare the same target UUID as student and admin. Leave purpose empty for DEFAULT.

**出处 / Sources**
- backend/src/main/java/edu/bsu/campus/DataMasking.java:47
- backend/src/main/java/edu/bsu/campus/DataMasking.java:71
- docs/10-dynamic-data-masking.md

## 第 11 页 / Slide 11. Disclosure decisions and purpose audit

**English**

The read first respects endpoint and target-record authorization. DEFAULT applies ownership and business scope. An explicit FULL request is restricted to administrator or registrar roles and requires a fixed purpose code. A missing purpose returns 400, and the parameter never grants a forbidden endpoint. A successful explicit full read appends one PII_UNMASK purpose event with actor and resource identifiers. It omits original personal values. JSON responses use no-store, and generated display placeholders cannot be submitted as original personal fields.

**中文对照**

读取首先保留原来的接口和目标记录授权。DEFAULT 根据本人和业务范围计算可见性。显式 FULL 只开放给管理员或教务，并要求固定用途代码；缺少用途返回 400，带了用途也不会得到原本禁止访问的接口权限。成功完整读取只追加一次 PII_UNMASK 用途审计，记录操作者和资源标识符，不记录完整姓名、邮箱或电话。响应禁止缓存，生成的展示掩码也不能当作原值回写。

**屏幕操作 / Show**

Open DataMasking.view, View.visibility and record in IDEA. Follow the flow from authorization to JSON and the successful audit branch.

**出处 / Sources**
- backend/src/main/java/edu/bsu/campus/DataMasking.java:47
- backend/src/main/java/edu/bsu/campus/DataMasking.java:64
- backend/src/main/java/edu/bsu/campus/DataMasking.java:129
- backend/src/main/java/edu/bsu/campus/Accounts.java:84

## 第 12 页 / Slide 12. Live comparison in Swagger and Navicat

**English**

I will use the same student UUID throughout. First the student reads /me and sees FULL. After logout and a fresh login, the administrator reads /admin/users/{id} with DEFAULT and sees MASKED. FULL without purpose returns 400. FULL with ACCOUNT_SUPPORT returns complete fields and adds a purpose-coded audit event. I finally query the audit record in Navicat and compare the encrypted personal columns before and after the reads. The academic and personal business rows remain unchanged. I refresh CSRF after login and before account switching.

**中文对照**

演示全程使用同一个学生 UUID。先由学生查 /me，得到 FULL；退出并重新登录管理员，用 DEFAULT 查询 /admin/users/{id}，得到 MASKED；选择 FULL 但不填用途会得到 400；填写 ACCOUNT_SUPPORT 后得到完整字段，并产生用途审计。最后在 Navicat 查这条审计，并比较读取前后的加密个人字段。业务原值保持不变，会话和审计变化是正常行为。每次登录后及切换账号前都刷新 CSRF，避免把会话问题误认为脱敏失败。

**屏幕操作 / Show**

Follow Live-Demonstration.md. Keep credentials private. For a concise meeting, demonstrate these five requests and leave extra role checks for questions.

**出处 / Sources**
- Live-Demonstration.md
- Database-Inspection.sql
- scripts/verify-data-masking.py
- docs/test-results/remote-data-masking-http.json

## 第 13 页 / Slide 13. Verification and remote deployment

**English**

The PostgreSQL run passed 48 tests. H2 passed 47 with one intentional database-specific skip. The shared HTTPS endpoint passed 32 real-session masking checks. The upgrade preserved 20 student profiles and 23 accounts, and fourteen business/schema tables matched their previous row counts and content digests. Session and audit writes are expected during verification. HTTPS health, Swagger, secure cookie attributes and the nine masking-query paths also passed. GitHub Actions passed the H2 build and isolated PostgreSQL tests. These results establish the recorded test scope, not complete security or production capacity.

**中文对照**

PostgreSQL 共 48 项测试全部通过；H2 通过 47 项，另有一项 PostgreSQL 专用权限测试按设计跳过。远程 HTTPS 用真实会话完成 32 项脱敏检查。升级保留 20 名学生和 23 个账号，十四张业务及迁移表的行数与内容摘要一致。验证期间正常会话和审计会发生变化。HTTPS、Swagger、Cookie 和九个脱敏查询入口也通过检查，GitHub 自动构建与隔离 PostgreSQL 测试均通过。这些是已记录范围的验证结果，不等同于已经证明生产吞吐或所有安全属性。

**屏幕操作 / Show**

Show the JSON evidence and GitHub Actions result. Explain the denominators and intentional skip before answering test-count questions.

**出处 / Sources**
- docs/test-results/data-masking-postgres/postgres-tests.json
- docs/test-results/data-masking-h2.json
- docs/test-results/remote-data-masking-http.json
- docs/test-results/remote-data-masking-deployment.json
- https://github.com/MakkaPakka996/campus-education-information-system/actions/runs/51833742005

## 第 14 页 / Slide 14. Progress against the individual work plan

**English**

The database, API and working server requirements now have concrete implementation and recorded evidence. The latest protection extension adds dynamic response masking while preserving encrypted storage and existing authorization. I would like feedback on the implemented disclosure rules and the next security evaluation. The remaining work includes frontend integration and evaluation across additional business cases. If the assessment requires database-native masking for direct SQL clients, that would be a separate DBMS-level extension. I will not describe it as completed in this release.

**中文对照**

数据库、API 与可运行服务器的要求都有实现和证据，本次进一步完成动态响应脱敏，并保留原有加密存储与授权机制。我希望老师重点确认当前字段披露规则是否符合业务需求，以及下一轮安全评估应补充哪些场景。后续仍包括前端联调与更多业务组合验证。如果验收要求 SQL 客户端直接查询也按数据库身份脱敏，那需要另做数据库层扩展，不能把它列为本阶段已完成。

**屏幕操作 / Show**

Return to the PPT after the live demonstration. Ask for feedback on policy scope and the next evaluation cases.

**出处 / Sources**
- Individual Work Plan, sections 1.1 and 1.2
- docs/10-dynamic-data-masking.md
- docs/06-test-report.md
