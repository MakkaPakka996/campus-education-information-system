# 阶段二：动态个人数据脱敏

本阶段在完整后端的真实接口中增加按查看者、记录归属和业务场景决定的字段脱敏。脱敏发生在 Java 服务端生成响应时；数据库继续保存原来的加密字段，未增加明文副本，也不需要新增表或迁移。

这是 **application-layer dynamic data masking（应用层动态字段脱敏）**。老师的 Cryptography.pdf 第 21–29 页使用 SQL Server 的 `MASKED WITH` / `UNMASK`，属于数据库层原生 DDM。本阶段没有实现 SQL Server 功能，也不把 PostgreSQL 中的密文显示称为 DDM。如果后续验收要求 Navicat 直接查询就按数据库用户返回格式化掩码，需要另行设计 DBMS 层方案。

## 一、读取流程和权限规则

实际顺序是：现有记录访问授权 → 读取密文字段 → 使用现有 Crypto 解密 → DataMasking 计算字段可见性 → 返回 JSON。

| 查看者与业务场景 | DEFAULT 下的结构化个人字段 |
| --- | --- |
| 资料本人：登录结果、`/me`、自己的档案、自己的导出 | FULL |
| REGISTRAR：已获准访问的教务档案、可选账号、班级名单、成绩册 | FULL |
| 任课 TEACHER：已通过所属授课班授权的名单与成绩册 | FULL，仅原有教学所需的姓名、学号 |
| ADMIN：其他人的账号、档案、名单、成绩册 | MASKED |
| 原本无权访问该记录的用户 | 仍返回 403；脱敏参数不授予记录访问权 |

接口新增 `dataVisibility: "FULL" | "MASKED"`。UUID、登录名、院系/班级关系、课程/成绩等原有业务字段保持原接口语义。选课目录中的任课教师姓名是用于选择课程的教学展示信息，按该业务场景保留；隐私工单自由文本仍通过原有本人/管理员案件权限读取，本阶段不对自由文本做自动实体识别脱敏。脱敏不是匿名化，也不替代加密、对象授权和数据库权限。

## 二、字段规则

| 字段 | 示例原值（合成） | MASKED 示例 |
| --- | --- | --- |
| 姓名 | Zhang KaiLin | `Z***` |
| 邮箱 | student@example.test | `s***@***` |
| 电话 | +375 (29) 123-45-67 | `****4567` |
| 学号/工号 | S20260001 | `****0001` |

姓名按 Unicode code point 处理，避免截断代理对；只有一个字符的姓名完全隐藏。邮箱同时隐藏域名，只有一个字符的本地部分也完全隐藏。电话只保留超过四位时的末四位数字；四位及更短的号码/标识符完全隐藏。可选电话为空时仍返回 null。掩码由固定格式生成，不向客户端附送原字段或密文。

生成的掩码只用于显示。姓名、邮箱、电话写入时会拒绝包含生成掩码占位符 `***` 的值，返回 `MASKED_VALUE_NOT_ALLOWED`；学号/工号原有格式校验也不允许星号。前端编辑之前应按权限取得真实值，不能把掩码直接回填提交。

## 三、显式完整读取与审计

受支持的读取接口可携带：

```text
disclosure=DEFAULT
```

或者：

```text
disclosure=FULL&purpose=ACCOUNT_SUPPORT
```

`FULL` 是 ADMIN/REGISTRAR 的显式读取选项，仍受接口角色和记录范围限制。用途必须为下列固定代码之一：

- `ACCOUNT_SUPPORT`
- `ACADEMIC_ADMINISTRATION`
- `PRIVACY_REQUEST`

用途是审计声明，不是授权凭证，也不表示业务审批已完成。教师和资料本人使用 DEFAULT 即可获得其已有业务权限需要的完整字段，不需要使用这个工作人员专用的显式 FULL 选项。

缺少用途返回 400 `UNMASK_PURPOSE_REQUIRED`；DEFAULT 携带用途返回 400 `UNMASK_PURPOSE_UNUSED`；未知枚举值返回 400 `INVALID_REQUEST`。成功的显式完整读取在同一事务中追加 `PII_UNMASK_<purpose>`，记录操作者 UUID、资源类型和资源 ID。列表读取每次请求记录一次，不按每行重复记录。不把姓名、邮箱、电话或自由填写的理由写入审计。失败、被拒绝、目标不存在的请求不留下成功的解除脱敏事件。

响应沿用 `Cache-Control: no-store`。读取与审计不会将展示掩码写回业务表。

## 四、已接入的接口

以下 GET 接口支持 `disclosure` 和可选 `purpose`：

| 接口 | 原有访问范围 |
| --- | --- |
| `/api/v1/admin/users` | ADMIN |
| `/api/v1/admin/users/{id}`（新增账号详情） | ADMIN |
| `/api/v1/academic/students`、`/academic/teachers` | ADMIN / REGISTRAR |
| `/api/v1/academic/students/{id}`、`/academic/teachers/{id}` | 本人或 ADMIN / REGISTRAR |
| `/api/v1/academic/accounts?role=STUDENT或TEACHER` | ADMIN / REGISTRAR |
| `/api/v1/offerings/{id}/roster` | ADMIN / REGISTRAR / 任课教师 |
| `/api/v1/offerings/{id}/grades` | ADMIN / REGISTRAR / 任课教师 |

账号创建的返回值也遵循默认策略：管理员创建别人的账号时，响应里的结构化个人字段为 MASKED，ID、角色、登录名等正常返回。本人登录、修改联系方式、个人导出仍返回本人完整资料。

## 五、Swagger 汇报演示

本机本阶段联调实例使用独立的 `campus-ddm` Compose 项目和 PostgreSQL 数据卷，监听 `http://127.0.0.1:8086/docs`（标准 Swagger 页面路径也可访问）。这是完整后端，使用合成教务数据；不应把旧实例的账号或学生 UUID 当作本实例的数据。

当前随机登录密码与 UUID 保存在 `.local/data-masking-accounts.json`；数据库密码和应用密钥在 `.local/data-masking.env`。这些文件仅保存在本机，不提交 Git，不复制到报告。

每次退出或切换账号，都先重新调用 GET csrf，并把新 token 填入 Swagger Authorize；登录成功后再刷新一次。浏览器自动保存会话 Cookie。可选参数 purpose 在 DEFAULT 场景留空，不填写字符串 `null`。

1. 在 Swagger 调用 `GET /api/v1/auth/csrf`，记下 token，并通过 Authorize 的 csrf 项填入。调用表单登录接口，使用本机账号文件中的 `student` 和当前密码。登录后再次获取 CSRF token。
2. 调用 `GET /api/v1/me`：查看完整姓名、邮箱、电话以及 `dataVisibility=FULL`。记下响应 `id`，即后续的学生 UUID。调用自己的学生档案可看到完整学号。
3. 通过 POST logout 注销，再以 `admin` 登录。调用 `GET /api/v1/admin/users/{id}`，disclosure 保持 DEFAULT、purpose 留空：姓名与邮箱成为掩码，可选电话为掩码或 null，`dataVisibility=MASKED`。
4. 同一个接口选择 FULL，先不填写 purpose，观察 400；再填 ACCOUNT_SUPPORT，观察完整字段和 `dataVisibility=FULL`。
5. 查询 `GET /api/v1/admin/audit-events`，定位 `PII_UNMASK_ACCOUNT_SUPPORT` 和同一个资源 UUID。审计只记录用途代码与标识符，不包含实际个人字段。
6. 改用 `student2` 查询第 2 步学生的教务档案，即使携带 FULL 和用途也返回 403。改用 `registrar`，相同档案 DEFAULT 返回教务业务允许的完整字段。
7. 任课教师读取自己的名单/成绩册获得教学所需的完整姓名和学号；管理员 DEFAULT 读取同一名单/成绩册，身份字段是掩码，成绩及关联 UUID 正常显示。

在 Navicat 连接 `127.0.0.1:55433` 的 campus/public，使用本机 env 对应的数据库账号密码，按学生 UUID 检查 `app_user` 和 `student_profile`。`name_cipher/email_cipher/phone_cipher/number_cipher` 继续是原有密文。应用账号 edu_app 没有数据库层“按学生身份动态解密并掩码”的机制；切换后端学生/教师登录，不会把共享的 edu_app 变成另一个 PostgreSQL 登录角色。

可用于比对存储状态的只读查询：

```sql
SELECT id, name_cipher, email_cipher, phone_cipher
FROM public.app_user WHERE id = '<student UUID>';

SELECT user_id, number_cipher, number_lookup
FROM public.student_profile WHERE user_id = '<student UUID>';

SELECT actor_id, action, resource_type, resource_id, outcome, created_at
FROM public.audit_event
WHERE action LIKE 'PII_UNMASK_%'
ORDER BY created_at DESC;
```

## 六、复现与测试

启动或重启本机本阶段完整联调实例：

```bash
bash scripts/start-data-masking.sh
```

脚本使用独立 Compose 项目 `campus-ddm`、`deploy/data-masking-local.compose.yml`、`.local/data-masking.env` 及 `.local/data-masking-accounts.json`。首次运行创建随机密钥/密码和合成教务数据；后续运行复用该实例，不覆盖密钥或重建种子账号。数据库数据卷与密钥必须成套保存。此命令只用于本机联调，不部署远程服务。

构建与 H2 验证：`bash scripts/build.sh`。隔离 PostgreSQL 全套测试与恢复验证：

```bash
python3 scripts/test-postgres.py --output-dir docs/test-results/data-masking-postgres
```

对已经准备好合成账号的本阶段运行实例执行真实 Cookie 会话验证：

```bash
python3 scripts/verify-data-masking.py
```

该验证器不写教务业务记录，会建立/注销会话并产生正常访问审计；报告只保存通过项、状态信息和目标 UUID，不保存口令、token、完整个人资料或密文。集成测试另外逐字段比较脱敏读取前后的原始存储行，验证掩码未被持久化。

实现入口：`DataMasking.java`（策略/掩码）、`Accounts.java`（账号）、`Catalog.java`（档案/可选账号）、`Enrollments.roster` 与 `Grades.offeringGrades`（教学名单/成绩册）。`CampusIntegrationTest` 覆盖身份/角色、所有读取分支、显式 FULL 审计、403/400/404、原数据不变及掩码写入拒绝；`DataMaskingTest` 覆盖短值、Unicode、空值与字段规则。

当前证据：PostgreSQL 48 个测试全部通过（42 个集成测试、6 个规则测试），运行角色仍为 edu_app；九张选定表备份恢复比较通过，恢复后的加密个人资料可以正常读取。H2 验证 47 个测试通过，另一个数据库权限专用测试按设计留到 PostgreSQL 执行。真实 HTTP 的 32 项检查结果见 `docs/test-results/data-masking-http.json`，隔离数据库证据见 `docs/test-results/data-masking-postgres/`。

## 七、共享远程环境发布

阶段二代码 `e221c8a` 已于 2026-12-25（UTC）发布到 [远程 Swagger](https://177-3-34-55.sslip.io/swagger-ui/index.html)。使用原有远程账号登录即可查看新增的 `dataVisibility`、`disclosure` 和 `purpose`；远程学生 UUID 需从当前登录响应或列表获取，不使用上文本机实例的示例 UUID。

升级前保留了私有数据库备份、旧源码/JAR、旧镜像及配置。升级后原有 20 名学生和 23 个账号保留，14 张业务及迁移表的行数/内容摘要逐表一致，原有密钥和账号文件也未改变。验证仅产生正常会话、限流与审计写入，没有重建种子数据或写入教务业务记录。

五个原有远程账号完成 32 项真实 HTTPS 检查，涵盖本人 FULL、管理员默认 MASKED、教务/任课教师业务范围、用途必填、显式完整读取、用途审计、越权拒绝、原资料未改变，以及 OpenAPI 参数。远程健康检查、Swagger、44 个接口路径、9 个脱敏查询入口、HTTPS 跳转和 Cookie 属性同时通过。证据见 `docs/test-results/remote-data-masking-http.json`、`docs/test-results/remote-data-masking-deployment.json`；升级与复验命令见 [远程部署说明](08-development-server.md)。源码的 GitHub Actions 验证也已通过，见 `docs/test-results/data-masking-github-ci.json`。

## 八、当前汇报材料

[汇报资料入口](reports/stage-2/README.md)于 2026-12-29 修订，包含 5 页英文 A4 签字报告、14 页英文 PPT、7 页中英文讲稿、IDEF1X/流程图、Swagger 操作步骤、只读 Navicat SQL 及逐页出处。材料区分应用层脱敏、DBMS 权限、九表恢复实验与十四表升级比较，保留各项测试的真实记录日期。远程 SEC101 示例在本次修订中重新读取；资料包不包含密码、密钥或私有账号清单。

参考：[SQL Server DDM 官方说明](https://learn.microsoft.com/en-us/sql/relational-databases/security/dynamic-data-masking?view=sql-server-ver17)、[PostgreSQL CREATE VIEW 文档](https://www.postgresql.org/docs/17/sql-createview.html)。两者用于说明实现边界；本阶段未将应用层策略冒充为 SQL Server 原生 DDM。
