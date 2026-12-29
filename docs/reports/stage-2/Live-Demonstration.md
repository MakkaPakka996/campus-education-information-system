# 动态脱敏现场演示 / Live demonstration

配合 PPT 第 7、10–13 页使用。建议主演示 5–7 分钟。英文报告仍是独立的 5 页签字版。

## 1. 选择同一个运行环境

| 环境 | Swagger | 私有账号清单 | PostgreSQL |
| --- | --- | --- | --- |
| 共享远程 | https://177-3-34-55.sslip.io/swagger-ui/index.html | 服务器 `.local/server-demo-accounts.json`；本机保留的远程清单 `.local/server-demo-accounts.json` | 服务器 `campus/public`，通过原 SSH 连接或 Navicat SSH 隧道查看 |
| 当前本机 | http://127.0.0.1:8086/swagger-ui/index.html | `.local/data-masking-accounts.json` | `127.0.0.1:55433/campus`，密码/密钥对应 `.local/data-masking.env` |

演示开始后全程使用所选环境。账号文件、学生 UUID、开课 UUID 和数据库连接必须来自同一个环境。远程保留原来的 23 个账号，本机是独立的 `campus-ddm` 实例。旧报告中的 UUID 不能代替当前响应。

本机需要重启时，在项目根目录执行 `bash scripts/start-data-masking.sh`，或双击本目录 `Start-Backend.command`。这是完整后端的启动脚本，会复用当前本机实例。IDEA 也可以运行 CampusApplication，但演示时不要同时让两个进程监听 8086。直接使用已经运行的服务最方便。

## 2. 每次登录的固定步骤

1. 展开 `GET /api/v1/auth/csrf`，点 **Try it out → Execute**，复制响应的 `token`。
2. 点页面 **Authorize**，在 `csrf` 项粘贴 token。浏览器自动保存会话 Cookie。
3. 展开 `POST /api/v1/auth/login`，选择表单输入 `loginName` 和当前密码。主流程先使用 `student`。执行后应为 200。
4. 登录成功后再次执行 GET csrf，并在 Authorize 中更新 token。会话轮换后不要继续使用旧 token。
5. 切换角色时，先 GET csrf 并更新 Authorize，再 POST logout，然后按上述步骤登录另一个账号。不要把 Authorize 当成用户名或密码登录框。

如果返回 `mustChangePassword=true`，先按 Swagger 的改密接口完成首次改密，再开始演示。当前已验证的五个核心账号已经完成此步骤。账号清单属于私密材料，不放在投影或报告中。

## 3. 先证明完整业务程序正在运行

以 student 登录，执行 `GET /api/v1/me/grades?page=0&size=20`。

讲法：**“The controller takes the student ID from the session. The service returns only this student’s active, published grades.”**

在响应中找到 `courseCode=SEC101`，记下 `enrollmentId` 和 `offeringId`。远程已重新确认的例子是 `score=90`、`version=2`，且有一条更正历史；精确记录见 `Observed-Example.json`。如果换了账号，以当次响应为准。

切到 Navicat，确认连接的是同一环境，在 campus/public 中运行 `Database-Inspection.sql` 的成绩查询。通过 `grade.enrollment_id = enrollment.id` 和 `enrollment.course_id = course.id` 找到同一条记录，打开 grade_revision 查看旧分数、新分数和原因。

代码位置：`StudyController.myGrades` → `Grades.studentGrades` → `Db.list`。请求负责查询，读取可增加 TRANSCRIPT_READ 审计，成绩和选课行保持原值。

## 4. 同一学生的 FULL 与 MASKED

### A. 本人读取

student 调用 `GET /api/v1/me`，记录响应 `id` 为本次目标 UUID。观察完整字段和 `dataVisibility=FULL`。再查询 `GET /api/v1/academic/students/{id}`，可查看本人完整学号。

讲法：**“The owner receives the complete personal fields. This UUID identifies the same stored record in the following requests.”**

### B. 管理员默认读取

退出 student，以 admin 登录。执行 `GET /api/v1/admin/users/{id}`：

- id 填刚才记录的学生 UUID。
- disclosure 选择 DEFAULT。
- purpose 留空，不输入 `null`。

预期 200、`dataVisibility=MASKED`，姓名类似 `D***`，邮箱类似 `s***@***`，电话为掩码或 null。查询对应学生档案时，学号也按策略显示掩码。

讲法：**“The administrator can access the record, but ordinary viewing returns a masked projection.”**

代码位置：`AuthController.user` → `Accounts.adminView` → `DataMasking.view` / `View.visibility` → `maskName`、`maskEmail`、`maskPhone`。

### C. 缺用途的显式 FULL

保持同一个接口和 UUID，disclosure 改成 FULL，purpose 留空。预期 **400 / UNMASK_PURPOSE_REQUIRED**。

讲法：**“An explicit full disclosure requires a stated purpose. The server rejects the incomplete request.”**

### D. 有用途的显式 FULL

选择 FULL，并把 purpose 设为 ACCOUNT_SUPPORT。预期 200、完整个人字段和 `dataVisibility=FULL`。

讲法：**“An authorized full read returns the original fields and records a purpose-coded audit event.”**

其他固定用途为 ACADEMIC_ADMINISTRATION 和 PRIVACY_REQUEST。用途只是一项审计声明，不代表已经完成业务审批，也不会授予原本没有的记录权限。

## 5. 在 Navicat 证明存储与审计的变化

1. 在请求开始前运行 SQL 中的个人字段快照，保留 `stored_fields_digest` 和密文字段。
2. 完成 DEFAULT、失败 FULL、成功 FULL 读取后，再执行同一 SELECT。摘要和原有加密字段应相同，业务表没有保存星号掩码。
3. 执行 SQL 中的审计查询，定位目标 UUID 的 `PII_UNMASK_ACCOUNT_SUPPORT`。它包含操作者、用途、资源标识符、结果和时间，不包含实际姓名、邮箱或电话。
4. 失败的缺用途请求不会增加“成功完整读取”的审计事件。正常登录、会话和其他访问审计可能另有变化，不应宣称整个数据库完全没有写入。

讲法：**“The ciphertext remains unchanged. Only the successful explicit disclosure adds the expected purpose audit.”**

代码位置：`DataMasking.record`、`Audit.record`。本实现位于 Java 响应层。Navicat 直接 SELECT 仍看到密文，不会随着浏览器切换学生/管理员会话而自动变成数据库原生 DDM。

## 6. 教师、教务与越权分支（老师追问时演示）

- registrar 查询同一学生档案，DEFAULT 返回教务业务允许的 FULL；它不能借 purpose 访问 ADMIN 专用账号接口。
- teacher 查询自己授课的 roster 或 grades，DEFAULT 返回教学所需的完整姓名和学号。先从 `GET /offerings?mine=true` 选择有学生的开课班。
- admin DEFAULT 读取同一名单或成绩册，身份字段 MASKED，成绩、UUID 和关联关系继续正常显示。
- student2 查询目标学生档案，即使携带 FULL 和用途仍返回 403。
- 展示用掩码不能当成原始姓名、邮箱或电话回填保存；服务返回 MASKED_VALUE_NOT_ALLOWED。

## 7. 汇报时展示的证据

| 证据 | 说明 |
| --- | --- |
| PostgreSQL 测试摘要 | 48 通过、0 跳过/失败/错误 |
| H2 摘要 | 47 通过、1 项 PostgreSQL 专用权限测试跳过 |
| 远程 HTTP 报告 | 五个真实账号会话完成 32 项检查 |
| 远程升级记录 | 14 张业务/迁移表内容与行数一致，保留 20 名学生及 23 个账号 |
| 恢复记录 | 隔离恢复实验比较 9 张选定表，并验证恢复后的资料读取 |
| OpenAPI | 44 个路径，9 个 GET 路径支持 disclosure/purpose |

恢复实验的 9 张表与升级比较的 14 张表是不同范围。测试结果覆盖已记录场景，不是吞吐率或完整安全证明。
