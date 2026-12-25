# 后端验证记录

初始执行日期为 2026-11-29，阶段一远程联调验证更新于 2026-12-02（Europe/Minsk），阶段二远程升级验证完成于 2026-12-25（UTC）。最终源码基于 Java 21、Spring Boot 4.1.3。记录来自本机和远程服务器的实际执行，未将未做的性能或安全实验计入结果。

## 阶段二：动态字段脱敏验证

以下是当前阶段的本机及远程结果，后文保留第一阶段的历史证据。

| 验证 | 实际结果 | 证据 |
| --- | --- | --- |
| H2：规则与接口测试 | 47 通过、1 跳过；跳过项为 PostgreSQL 专用权限测试 | `test-results/data-masking-h2.json`；规则 6 项、集成 42 项 |
| PostgreSQL：规则与接口测试 | 48 通过、0 跳过/失败/错误 | `test-results/data-masking-postgres/postgres-tests.json`（完整日志保留在本机） |
| 隔离库备份恢复 | 九张选定表行数/摘要一致，空会话表重建，恢复后真实登录可读加密个人资料 | `test-results/data-masking-postgres/postgres-restore.json` |
| 真实 HTTP 脱敏验证 | 32 项检查通过；独立 Cookie 会话，业务数据只读 | `test-results/data-masking-http.json` |
| 远程 HTTPS 脱敏验证 | 32 项真实接口检查通过，使用原有远程五账号及 Cookie 会话 | `test-results/remote-data-masking-http.json` |
| 远程保留数据升级 | 14 张业务及迁移表行数/内容摘要一致；20 名学生、23 个账号；私有配置及账号文件未改变 | `test-results/remote-data-masking-deployment.json` |
| 远程入口与会话 | 健康检查、Swagger、44 个 OpenAPI 路径、9 个脱敏查询入口、HTTPS 跳转和 Cookie 属性通过 | 同上 |
| GitHub Actions | 源码提交 e221c8a 的 H2 构建及隔离 PostgreSQL 测试/恢复通过 | `test-results/data-masking-github-ci.json` |
| 完整合成教务流程 | 四角色，20 名学生，选课/成绩发布更正/隐私处理/导出通过 | `test-results/data-masking-http-seed.json` |
| OpenAPI | 当前运行服务导出 44 个路径，包含账号详情及 disclosure/purpose 参数 | `openapi.json` |
| JaCoCo | 行 79.82%（1076/1348），分支 64.82%（269/415） | `test-results/data-masking-coverage.json` |

新增断言覆盖默认脱敏、本人/教务/任课教师的业务范围、显式完整读取用途与审计、列表和成绩册的一致策略、403/400/404、短值/Unicode/null、原始加密存储未改变，以及拒绝把展示掩码保存为个人字段。此实现为应用层动态脱敏，未将它表述为 SQL Server 原生 DDM。测试计数和覆盖率不表示已穷尽全部业务组合或安全风险。

下列“测试结果”和覆盖率属于第一阶段归档，未覆盖本次后加的脱敏策略。阶段二远程发布结果以上表的新证据为准，旧 HTTPS 报告保留为历史记录。

## 测试结果

| 验证 | 实际结果 | 证据 |
| --- | --- | --- |
| H2 集成测试 | 33 项中 32 通过、1 跳过、0 失败/错误；跳过项为仅 PostgreSQL 的权限测试 | `test-results/h2-tests.log` |
| PostgreSQL 17 集成测试 | 33 通过，0 跳过/失败/错误；测试类耗时 13.21 秒 | `test-results/postgres-tests.log` |
| DB runtime 权限 | DDL、建角色、读迁移历史、修改/删除审计和更正历史被拒绝 | 同上，postgresRuntimePrivilegesAreRestricted |
| 备份恢复 | 九张表行数与内容摘要匹配；恢复后的真实 HTTP 登录可读取加密邮箱和姓名 | `test-results/postgres-restore.json` |
| Docker 启动 | 本机 Java 21 镜像、独立迁移进程、PostgreSQL 内网和 API localhost:8085 实际运行 | compose.yml；本地 `docker compose ps` |
| 真实 HTTP 回归 | 四角色登录、Cookie 属性、越权拒绝、开课选课、草稿隐藏、发布/更正/归档、导出、退出均通过 | `test-results/http-regression.json` |
| 合成数据初始化 | 通过真实 API 创建五账号、档案和课程并验证主流程；该初始步骤执行于升级前，升级后另有完整 HTTP 回归 | `test-results/http-smoke.json` |
| OpenAPI 导出 | 最终运行服务导出 43 个路径；同一路径可能有多个 HTTP 方法 | `openapi.json` |
| JS 客户端 | Node 语法检查通过；浏览器最终 UI 联调仍由前后端协作执行 | `frontend-example/campus-client.mjs` |
| OSV 依赖匹配 | 86 个 Maven runtime 坐标，0 个版本匹配已知公告 | `test-results/dependency-audit.json` |
| 远程 HTTPS API | Let’s Encrypt 证书、HTTP 跳转、Secure/HttpOnly/SameSite Cookie、四角色业务回归均通过 | `test-results/remote-https-regression.json` |
| 远程合成学生数据 | 经认证 API 将学生档案从 2 条补足到 20 条；数据库直接计数同为 20 | `test-results/remote-student-seed.json` |
| 远程接口边界 | 登录、CSRF、角色/对象授权、CORS、输入和请求体限制共 38 项通过，0 项失败 | `test-results/remote-api-report.md` |

## 集成测试覆盖的行为

认证、会话 ID 轮换、Cookie HttpOnly、退出、未授权和 CSRF；初始强制改密、改密/停用/重置后的会话撤销；加密 AAD 和不暴露原文；学生资料横向访问、教师授课对象范围、精简名册；参数验证、额外 JSON 字段、分页/请求大小、CORS、SQL 注入输入；最后一个名额的双请求竞争、重复选课、退课复选、过期选课窗口、停学、教师/教室/学生时间冲突；开课状态和版本；历史课程信息冻结；草稿不可见、整班成绩原子发布、跨教师评分拒绝、已发布成绩带理由更正、版本冲突；隐私请求隔离、姓名更正与审计最小化、个人导出；PostgreSQL 外键与角色权限。

测试会通过 fixture 为每例建立独立数据，但每个业务断言执行实际服务和数据库代码。HTTP 脚本另行验证真实端口、Cookie、表单登录和 JSON 请求，不把 MockMvc 结果误作完整浏览器体验。远程学生数据全部使用 `example.test` 邮箱和 Demo 姓名，经管理员与教务 API 创建，没有绕过服务直接插表。

## 覆盖率

第一阶段归档的累计 JaCoCo（H2 与 PostgreSQL）行覆盖率 **70.88%（869/1226）**，分支覆盖率 **56.23%（194/345）**。机器可读数据为 `test-results/coverage.json`；当前构建的 HTML 在本机 `backend/target/site/jacoco/index.html`，阶段二结果见上表。

尚未覆盖全部异常路径、部署故障和业务组合；覆盖率是代码执行指标，不是正确性或安全评分。双请求容量测试验证竞态一致性，没有得出吞吐率、延迟 SLA 或大量同时选课结论。

## 依赖风险处理

初始 Spring Boot 3.5.16 解析的 68 个 runtime 组件中，OSV 命中 7 个包版本。核对公告后迁移到 Spring Boot 4.1.3 和相应 starter/Jackson 3，并重新执行两种数据库、恢复和真实 HTTP 验证。原始公告保存在 `test-results/dependency-advisories-initial.json`，表示升级前证据，不是最终未修复清单。

| 组件 | 升级前 | 最终运行依赖 |
| --- | --- | --- |
| Spring Web MVC | 6.2.19 | 7.0.11 |
| Tomcat embed core | 10.1.55 | 11.0.27 |
| Jackson 2 core/databind | 2.21.4 | 2.21.8（文档相关传递依赖）；HTTP 主链为 Jackson 3.1.8 |
| Log4j API | 2.24.3 | 2.25.5 |
| PostgreSQL JDBC | 42.7.11 | 42.7.14 |
| Commons Lang | 3.17.0 | 3.20.0 |

最终查询时间见 JSON。OSV 是版本匹配服务，可能有数据延迟，不包含所有未知漏洞；本次没有扫描 build/test 插件、容器 OS 和前端项目。不能表述为“系统没有漏洞”。再次发布时需要重新解析依赖并复查。

## 复现

```bash
bash scripts/build.sh
python3 scripts/test-postgres.py
python3 scripts/verify-demo.py
python3 scripts/seed-students.py --url https://177-3-34-55.sslip.io --credentials .local/server-demo-accounts.json --minimum 20
mvn -B -f backend/pom.xml dependency:list -DincludeScope=runtime -DoutputFile=target/runtime-dependencies.txt
python3 scripts/audit-dependencies.py
```

verify-demo 要求 seed 产生的本地随机账号文件，会增加一组明确标为验证用途的合成课程和学期。PostgreSQL 脚本仅创建和删除自己的随机测试容器，不修改现有演示库。阶段二源码提交 `e221c8a` 的 [GitHub Actions 验证](https://github.com/MakkaPakka996/campus-education-information-system/actions/runs/51832675490) 已完成且通过，实际执行了 H2 构建测试及隔离 PostgreSQL 测试/恢复；结果元数据见 `test-results/data-masking-github-ci.json`。
