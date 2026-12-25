**教育机构信息系统后端完整讲解**

> 阶段一演示存档：下文的“本次启动”和端口、数据卷描述对应当时的演示环境。阶段二动态脱敏的当前启动方式、账号文件和规则见 [动态字段脱敏](10-dynamic-data-masking.md)，共享远程环境见 [远程部署说明](08-development-server.md)。

这份说明以本项目原有源码、保留的 PostgreSQL 数据库和本次实际接口读取为依据。后端主程序是 backend/target/campus-backend-1.0.0.jar。之前的演示脚本调用的也是这个 JAR。脚本负责准备合成数据和发送请求，所有账号、教务、选课、成绩和数据保护逻辑都在后端源码中。

本次启动的是原项目 campus-edu，继续使用原有 campus-edu_campus-db 数据卷。没有重新建立业务数据库，也没有新增学籍、课程、选课或成绩数据。为展示系统，我使用四种现有角色登录并读取接口。登录、会话和部分读取会按程序设计产生审计记录。

**一、现在运行的到底是什么**

| 入口 | 当前用途 |
|---|---|
| http://127.0.0.1:8086/docs | 原项目完整后端的 Swagger 文档 |
| http://127.0.0.1:8086/api-docs | 实际运行服务导出的接口规范 |
| 127.0.0.1:55433 / campus | 原项目 PostgreSQL 数据库的本机查看端口 |
| Navicat 的 Campus backend PostgreSQL | 已连接原项目数据库 |
| http://127.0.0.1:8085 | 原先运行的完整 JAR，使用本机 H2 文件数据库，继续保留 |

8085 的实际文件是 .local-data/campus.mv.db。8086 的数据库来自原项目 Docker volume。两者使用相同 JAR，数据库配置和保存的数据各自独立。此前另外准备的 campus-report-postgres 是彩排库，当前说明的记录来自原项目数据库。

为了保留 8085，临时查看配置位于 .local/backend-inspection.compose.yml，将容器后端的主机端口设为 8086，并为数据库开放仅本机可用的 55433。compose.yml 原文件未修改。数据库原有内部网络仍保留，增加的 inspection 网络用于本机数据库访问。

在 deliverables/Backend-Complete-Walkthrough 中双击“启动完整后端.command”可以重新启动这一组服务。Docker Desktop 需要保持运行。

**二、项目启动过程**

入口是 [CampusApplication.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/CampusApplication.java)。

1. Java 执行 main，Spring Boot 创建应用、Controller、Service 和数据库连接池。
2. postgres 配置从环境读取 DB_URL、DB_USER、DB_PASSWORD，并使用 edu_app 访问数据库。
3. 单独的 migrate 进程以 edu_owner 身份执行 Flyway 迁移。应用本身关闭自动迁移，避免运行账号需要建表权限。
4. Flyway 依次执行 V1__campus.sql、V2__sessions.sql、V3__runtime_privileges.sql，并在 flyway_schema_history 记录版本。
5. Bootstrap 只会在数据库中不存在管理员时创建初始管理员。已有账号和密码不会因为重启被覆盖。
6. Tomcat 提供 HTTP 接口。GET /health 同时执行 SELECT 1，以确认应用可以访问数据库。

来源为 application.yml、application-postgres.yml、compose.yml、Bootstrap.java 和三个迁移文件。

**三、整个程序的分层**

一个请求先经过 RequestFilter 和 Spring Security，再进入 Controller。Controller 校验参数并调用对应 Service。Service 判断角色、记录所有者和业务状态，在事务中通过 Db / JdbcTemplate 访问 PostgreSQL。响应以 JSON 返回。

用户请求“查看自己的成绩单”时，StudyController.myGrades 将当前会话的用户 ID 交给 Grades.studentGrades。后者限制本人或教务角色的访问范围，联查 grade、enrollment、course，只返回仍在读且已经发布的成绩，并记录成绩单读取事件。

用户请求“更正成绩”时，StudyController.correct 调用 Grades.correct。服务检查教务或管理员角色，锁定相关数据，检查 expectedVersion，写入 grade_revision、更新 grade、追加 audit_event。这些写入处于同一个数据库事务。

**四、账号、认证和权限**

主要文件为 AuthController.java、Accounts.java、SecurityConfig.java、Access.java 和 Bootstrap.java。

系统有 ADMIN、REGISTRAR、TEACHER、STUDENT 四种固定角色。管理员创建账号、启用或停用非管理员账号、重置初始密码，以及纠正姓名。教务在已经存在的学生、教师账号上建立档案。账号创建与学籍建档是两个步骤。

app_user 保存登录名、角色、账号状态、密码哈希和加密个人信息。student_profile 和 teacher_profile 保存相应学籍或任职资料，它们的 user_id 同时是主键和指向 app_user 的外键。

认证采用服务端会话。浏览器或 curl 先请求 CSRF 令牌，再提交登录表单。登录成功后会话 ID 轮换，后续请求携带 CAMPUSSESSION Cookie。写请求附带 X-CSRF-TOKEN。会话保存到 spring_session 和 spring_session_attributes。

初始密码必须修改。修改、管理员重置或停用账号会撤销既有会话。每次请求还会检查 enabled 和 auth_version。角色判断以外，业务服务还会检查具体记录，例如教师是否负责这个授课班，学生是否正在读取自己的成绩。

**五、教务基础数据和档案**

主要文件为 AcademicController.java 和 Catalog.java。

| 数据表 | 业务意义 |
|---|---|
| department | 院系 |
| academic_class | 学生所属的行政班，包含入学年份 |
| academic_term | 学期、起止日期与选课窗口 |
| course | 课程目录，包含课程代码、名称和学分 |
| student_profile | 学生档案、行政班、学籍状态和加密学号 |
| teacher_profile | 教师档案、所属院系和加密工号 |

要区分 academic_class 和 course_offering。academic_class 是学生长期所属的行政班。course_offering 是某门课在某个学期实际开的一个授课班。

也要区分 course 和 course_offering。course 描述“数据库安全这门课程是什么、多少学分”。course_offering 描述“这学期A班由谁教、能容纳多少人、现在是否开放选课”。

课程一旦用于开课，程序会冻结影响历史记录的代码、名称、院系和学分。若培养方案改变，可创建新课程记录，避免旧成绩对应的课程含义被改写。

**六、开课、排课和课程状态**

仍由 Catalog.java 实现。

course_offering 关联 course、academic_term 和 teacher_profile，保存 section、capacity、status、version。offering_meeting 保存同一授课班的多个每周课表项，主键是 offering_id 和 ordinal 的组合。

开课按 DRAFT、OPEN、CLOSED、ARCHIVED 顺序变化。DRAFT 允许修改教师、课表和容量，也允许删除草稿。OPEN 允许在学期窗口内选退课。CLOSED 停止选退课并进入评分。ARCHIVED 要求所有在读选课都有已发布成绩。

开放课程前会检查教师和教室的时间冲突。每个变更请求带 expectedVersion，程序用它判断客户端是否基于过期数据操作。

**七、选课和退课**

主要文件为 StudyController.java 和 Enrollments.java。

学生选课时，服务依次确认学生账号与学籍状态、课程和开课状态、学期选课时间、已有选课、剩余容量和个人课表冲突。通过校验后写入 enrollment 并追加审计记录。

enrollment 是学生与具体授课班之间的关联表。除了 offering_id，还保存 course_id 和 term_id。三个开课引用列共同组成一条复合外键，保证选课记录的课程、学期与所选授课班相符。UNIQUE(student_id,course_id,term_id) 防止同一学生在同一学期重复选择同一课程的不同班。

退课将 status 改为 DROPPED，保留历史。再次选择时可以复用原记录。已经存在成绩的选课不能随意退课或换班。

关键写入使用数据库事务和行锁，依次锁定学期、授课班和学生记录，以保证当前实现下的一致性。已有测试验证两个请求争最后一个名额时只有一个成功。大规模吞吐量仍需单独评估。

**八、成绩管理与更正历史**

主要文件为 StudyController.java 和 Grades.java。

| 操作 | 程序行为 |
|---|---|
| 录入草稿 | 教师只能评分本人负责的授课班，选课必须已经关闭 |
| 修改草稿 | 检查版本，更新当前分数 |
| 学生查成绩 | 只返回本人的已发布成绩 |
| 整班发布 | 检查每个在读学生都有成绩，在同一事务发布 |
| 正式更正 | 教务或管理员提交当前版本和原因，保留旧分与新分 |
| 查历史 | 返回权限范围内的成绩更正记录 |

grade.enrollment_id 同时是主键和外键，所以一条选课最多有一条当前成绩。grade_revision 使用独立主键，因此同一成绩可以保留多次更正记录。published_at 为空表示草稿，version 用于发现冲突。

更正时先检查角色和版本，再写 grade_revision、更新 grade、追加 audit_event。老师普通评分接口不能直接覆盖已经发布的成绩。

**九、个人数据保护的具体实现**

主要文件为 Crypto.java、Accounts.java、Catalog.java、PrivacyService.java 和 SecurityConfig.java。

| 数据 | 当前实现 |
|---|---|
| 姓名、邮箱、电话 | AES-256-GCM 字段加密 |
| 学号、工号 | 加密保存，并生成精确查重索引 |
| 邮箱查重 | 使用独立密钥的 HMAC-SHA256 lookup |
| 密码 | 使用带盐的 PBKDF2 哈希 |
| 隐私请求和处理答复 | 加密保存 |
| 分数、选课关系与更正理由 | 普通业务字段，通过访问权限和历史记录管理 |

Crypto.encrypt 使用随机 nonce，并把账号或记录 UUID 与字段名绑定到该字段的加密操作。授权用户读取资料时，服务调用 Crypto.decrypt 生成可读响应。密钥从外部配置读取。

同一个邮箱需要可读展示，也需要检测重复，因此分别保存 email_cipher 和 email_lookup。HMAC 查重值用于精确相等判断。密码使用哈希进行验证，应用不提供密码解密或原密码查询。

返回用户资料时，Accounts.UserView 只包含允许返回的字段。密码哈希和密文字段不会直接作为用户资料响应返回。

这些是已实现的存储与访问机制。其功能验证不等于证明所有安全要求都已满足。

**十、个人导出、隐私申请与审计**

主要文件为 PrivacyController.java、PrivacyService.java 和 Audit.java。

用户可以导出自己的账号、相应档案、选课、已发布成绩和隐私申请。输出不包含密码哈希。

隐私申请创建后为 OPEN，管理员处理为 FULFILLED 或 REJECTED。申请详情与答复均加密。姓名更正由单独的管理员姓名更正接口完成，处理申请接口记录处理结果。将申请标记为 FULFILLED 不会自动擦除学籍或备份。

audit_event 记录操作类型、主体 UUID、对象、结果和时间。管理员可以查询审计。应用运行角色在 audit_event 和 grade_revision 上只有 SELECT 与 INSERT 权限，因此不能用这个账号改写或删除历史。数据库所有者和受控运维账号具有不同权限范围。

audit_event.actor_id 和资源 ID 没有声明外键，因此不能把它们在关系图中画成数据库强制维护的关系。

**十一、请求校验、限流、错误响应与辅助类**

RequestFilter 为请求生成 X-Request-ID，设置响应头，限制请求体大小。Requests 定义输入结构及 Bean Validation 约束，PageResult 统一分页。

RateLimiter 把固定窗口的计数保存到 rate_bucket，当前用于登录和 CSRF 获取频率控制。数据库里保存经过带密钥处理的限流标识。

ApiException 表示明确的业务错误。ApiErrors 把业务冲突、参数错误、数据库约束错误和未处理异常转换成统一 JSON，包括 code、message、fields、requestId 和 timestamp。

Db 封装参数化 JdbcTemplate 访问。OpenApiConfig 配置接口文档。应用没有使用 ORM 实体自动暴露数据库行。

**十二、17张表全部对应到哪里**

| 表 | 来源和目的 |
|---|---|
| app_user | 账号与加密联系资料 |
| department | 院系 |
| academic_class | 行政班 |
| student_profile | 学生档案 |
| teacher_profile | 教师档案 |
| academic_term | 学期与选课窗口 |
| course | 课程目录 |
| course_offering | 具体学期授课班 |
| offering_meeting | 每周课表项 |
| enrollment | 选退课记录 |
| grade | 当前成绩与发布状态 |
| grade_revision | 正式成绩更正历史 |
| privacy_request | 个人数据申请与处理结果 |
| audit_event | 操作记录 |
| rate_bucket | 限流窗口计数 |
| spring_session | 服务端会话元数据 |
| spring_session_attributes | 会话属性 |

108个字段和19条外键来自这17张表。Navicat 显示的第18张 flyway_schema_history 用于记录迁移版本。

完整关系图位于 [schema-idef1x.png](/Users/she11f/Desktop/毕设/docs/diagrams/schema-idef1x.png)。完整字段定义与约束在 [数据字典](/Users/she11f/Desktop/毕设/docs/02-data-model.md)。V1 实现业务表，V2 实现会话表，V3 分配运行权限。

**十三、原数据库当前实际有什么**

本次读取的业务数据是5个账号、2个学生档案、1个教师档案、1个院系、1个行政班、2个学期、3门课程、3个授课班、3条选课、2条当前成绩、2条成绩更正和1条隐私申请。

| 登录名 | 课程 | 开课状态 | 选课状态 | 分数 |
|---|---|---|---|---|
| student | SEC101 | CLOSED | ENROLLED | 90 |
| student | WEB201 | OPEN | ENROLLED | 尚无成绩 |
| student2 | VERIFY-4F2D7B7F | ARCHIVED | ENROLLED | 85 |

这些记录是原工程保留下来的合成数据，包含此前验证流程的记录。远程联调环境中的20名学生不在这个本地数据集中。

Navicat 已建立 Campus backend PostgreSQL，并保存“后端全流程数据”查询。该查询联查 app_user、course、course_offering、enrollment 和 grade。右侧显示三条上述记录。

如需展示其他模块，将 [数据库展示.sql](/Users/she11f/Desktop/毕设/deliverables/Backend-Complete-Walkthrough/数据库展示.sql) 中相应 SELECT 复制到该连接的新建查询中执行。文件包含账号档案、课程课表、全部选课成绩、更正历史、个人字段密文、隐私申请、真实约束、历史表权限和审计。所有语句都是查询。

数据库连接密码仍在私有 .local/compose.env，另整理了 .local/backend-inspection/Navicat-connection.txt。Navicat 未保存密码。

**十四、现在可以验证的全部接口**

本次从8086实际运行服务导出43条路径、51个HTTP操作。认证与账号13项，教务21项，选课和成绩11项，隐私和审计6项。

已用本地现有四种角色完成登录和实际GET读取。管理员读到5个账号与1条隐私申请，教务读到2名学生、1名教师、3门课程和2个学期，教师读到3个本人授课班，student读到2条自己的选课和1条已发布成绩。

接口全表见 [全部接口.csv](/Users/she11f/Desktop/毕设/deliverables/Backend-Complete-Walkthrough/全部接口.csv)，本次运行证据见 [数据库现状.json](/Users/she11f/Desktop/毕设/deliverables/Backend-Complete-Walkthrough/数据库现状.json)。审计与会话计数会随操作变化，快照中的计数带有采集时间。

**十五、完成范围**

后端主体已经具备可运行、可测试和可交接的实现。先前保存的 PostgreSQL 集成测试为33项通过，远程HTTP检查为38项通过。本次没有重跑这两组全量测试，本次检查的是原项目启动、现存数据库和四角色读取。

正式前端及联合验收、进一步安全与性能评估、论文论证和正式运行制度仍然需要完成。当前程序没有自动学籍擦除、SSO、GPA换算、校园收费或宿舍管理功能。这些不在当前设计实现的业务范围内。

**源码阅读顺序**

先看 CampusApplication，然后看四个 Controller 确认接口，再读 Accounts、Catalog、Enrollments、Grades、PrivacyService 的业务实现，最后对照 SecurityConfig、Crypto、Db、Audit 和SQL迁移。下面的文件清单覆盖当前全部23个Java源文件。


| Java文件 | 职责 |
|---|---|
| [AcademicController.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/AcademicController.java) | 教务与开课HTTP接口 |
| [Access.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Access.java) | 当前操作者与四角色判定 |
| [Accounts.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Accounts.java) | 账号、密码、资料与会话撤销 |
| [ApiErrors.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/ApiErrors.java) | 统一HTTP错误响应 |
| [ApiException.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/ApiException.java) | 业务异常 |
| [Audit.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Audit.java) | 操作记录写入 |
| [AuthController.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/AuthController.java) | 身份与账号HTTP接口 |
| [Bootstrap.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Bootstrap.java) | 新数据库的初始管理员创建 |
| [CampusApplication.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/CampusApplication.java) | 程序启动与独立Flyway迁移入口 |
| [Catalog.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Catalog.java) | 教务目录、档案、排课和开课状态 |
| [Crypto.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Crypto.java) | 个人字段加解密与查重值 |
| [Db.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Db.java) | 参数化JDBC访问和字段转换 |
| [Enrollments.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Enrollments.java) | 选课、退课、容量和时间冲突 |
| [Grades.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Grades.java) | 草稿、发布、成绩更正和历史 |
| [OpenApiConfig.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/OpenApiConfig.java) | 接口文档配置 |
| [PageResult.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/PageResult.java) | 分页响应与分页校验 |
| [PrivacyController.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/PrivacyController.java) | 个人导出、隐私申请与审计HTTP接口 |
| [PrivacyService.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/PrivacyService.java) | 个人导出、隐私申请和审计查询 |
| [RateLimiter.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/RateLimiter.java) | 数据库固定窗口限流 |
| [RequestFilter.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/RequestFilter.java) | 请求标识、请求体限制和响应头 |
| [Requests.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/Requests.java) | 请求字段与校验规则 |
| [SecurityConfig.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/SecurityConfig.java) | 登录、会话、CSRF、CORS和密码验证配置 |
| [StudyController.java](/Users/she11f/Desktop/毕设/backend/src/main/java/edu/bsu/campus/StudyController.java) | 选退课与成绩HTTP接口 |
