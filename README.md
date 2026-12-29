# 教育机构信息系统后端 · Zhang KaiLin

本项目实现校园教务业务及个人数据保护，供 Xia Ruichao 对接前端。导师已在 2026-11-29 明确纠正培养计划中的会议管理文字；当前实现不包含会议管理。

Java 21 · Spring Boot 4.1.3 · PostgreSQL 17 · Spring Security/Session · Flyway · OpenAPI

## 已实现

- 四种角色：管理员、教务、教师、学生；登录、强制初始改密、会话撤销、管理员重置密码。
- 院系、班级、学生/教师档案、课程、学期、授课班和每周课表。
- 排课冲突检查、容量控制、选退课、同课程去重和学生课表冲突检查。
- 教师录入草稿成绩、整班发布；教务按版本更正已发布成绩并保留历史。
- 个人信息字段加密、独立 HMAC 索引、个人导出、隐私申请及处理、权限范围内审计。
- PostgreSQL 迁移/运行账号分离、历史表只追加权限、备份恢复验证。
- 应用层动态字段脱敏：按本人、教务、教学名单及管理员场景返回 FULL/MASKED，显式完整读取需要用途代码并审计。见[阶段二说明](docs/10-dynamic-data-masking.md)。

具体业务规则是本项目的设计选择；教师确认的是课题方向，未逐项指定上述功能。范围见 [需求基线](docs/00-requirements-baseline.md)。

## 快速启动

需要 Java 21、Maven 3.9+、Python 3.10+；完整 PostgreSQL 演示需要 Docker 和 Compose。

```bash
bash scripts/build.sh
bash scripts/docker-up.sh
python3 scripts/seed-demo.py --env-file .local/compose.env
```

启动脚本等待 `/health` 返回 UP。随后打开 [接口文档](http://localhost:8085/docs)。演示账号的随机密码保存在本机 `.local/demo-accounts.json`，包含 `admin`、`registrar`、`teacher`、`student`、`student2`，不放入交接包。后端监听 localhost:8085，前端开发来源默认为 localhost:5173。

`seed-demo.py` 会继续通过真实 API 将学生档案补足到 20 条。已有演示库只需执行以下幂等命令：

```bash
python3 scripts/seed-students.py --credentials .local/demo-accounts.json --minimum 20
```

无需 Docker 的快速演示：运行 `bash scripts/run-demo.sh`，另开终端运行 `python3 scripts/seed-demo.py`。它使用本地 H2 文件，仅用于联调，不能验证 PostgreSQL 权限保护。不要同时启动两个 8085 实例。

密钥和数据库密码由脚本自动随机生成，分别保存在 `.local/demo.env` 或 `.local/compose.env`。这些文件必须随对应数据库安全保存；丢失密钥会导致旧资料无法解密。首次管理员密码只在新库生效。

## 共享联调环境

临时 HTTPS 地址为 [https://177-3-34-55.sslip.io](https://177-3-34-55.sslip.io)，在线 Swagger 为 [/docs](https://177-3-34-55.sslip.io/docs)。该环境运行 PostgreSQL 17，包含 20 条纯合成学生档案。前端应按 [远程服务器说明](docs/08-development-server.md) 使用 Vite `/api` 代理，不能把演示密码写入代码或 Git。

动态脱敏阶段已发布到上述共享 HTTPS 环境，继续使用原有远程账号和数据库。远程 32 项真实接口检查通过，14 张业务及迁移表的行数/内容摘要在升级前后一致，见 [部署验收](docs/test-results/remote-data-masking-deployment.json)。本机独立实例为 [8086 Swagger](http://127.0.0.1:8086/docs)，可用 `bash scripts/start-data-masking.sh` 启动/重启，其账号保存在本机 `.local/data-masking-accounts.json`；本机与远程的账号文件、UUID 不通用。详细规则见 [阶段二说明](docs/10-dynamic-data-masking.md)。

## 交接入口

| 材料 | 内容 |
| --- | --- |
| [最新汇报资料](docs/reports/stage-2/README.md) | 12 月 29 日修订：5 页英文签字报告、14 页英文 PPT、7 页中英文讲稿及 Swagger/Navicat 演示；含动态脱敏与已记录的远程验收 |
| [给 Xia Ruichao 的交接说明](docs/04-frontend-handoff.md) | 登录协议、页面接口、状态、错误码与联调顺序 |
| [Fetch 客户端](frontend-example/campus-client.mjs) | Cookie、CSRF、登录改密、统一错误 |
| [OpenAPI](docs/openapi.json) / [响应示例](docs/api-examples.json) | 实际运行服务导出的接口与合成数据 |
| [系统设计](docs/01-system-design.md) | 角色矩阵、架构、事务和业务边界 |
| [IDEF1X 与数据字典](docs/02-data-model.md) | 两张可编辑 SVG、字段/约束与建模依据 |
| [安全设计](docs/03-security.md) | 威胁、加密、数据库权限及保护边界 |
| [运维手册](docs/05-operations.md) | 部署、密钥管理、备份与恢复 |
| [测试报告](docs/06-test-report.md) | 真实测试计数、依赖检查、覆盖率及局限 |
| [论文与答辩衔接](docs/07-thesis-roadmap.md) | 培养计划要求与证据的对应关系 |
| [远程联调环境](docs/08-development-server.md) | HTTPS 地址、Vite 代理、部署及生产切换要求 |
| [动态字段脱敏](docs/10-dynamic-data-masking.md) | 阶段二规则、接口变化、审计及 Swagger/Navicat 演示；本机新联调实例说明 |

## 验证与交付

```bash
# H2 集成测试 + 可运行 jar
bash scripts/build.sh
# 一次性隔离 PostgreSQL 测试、账号权限、备份恢复；需要已构建 jar
python3 scripts/test-postgres.py
# 对已创建合成账号的运行服务验证完整 HTTP 流程
python3 scripts/verify-demo.py
# 将已有演示库的学生档案补足到至少 20 条
python3 scripts/seed-students.py --credentials .local/demo-accounts.json --minimum 20
# 生成不含密钥、数据库文件及演示凭据的交接 ZIP
python3 scripts/package-handoff.py
```

Java/Maven 非默认路径时先设置 JAVA_HOME。`scripts/test-postgres.py` 只使用自行创建的随机容器，不连接已有业务数据库。原始测试报告和漏洞查询结果在 `docs/test-results/`。

目录 `backend/` 为全部后端源代码和 SQL，`deploy/` 为数据库初始化，`scripts/` 为构建与验证，`frontend-example/` 为接口调用示例。`archive/` 里的会议草案已废弃，不参与构建或交接。

本版本提供可演示、可测试、可交接的后端工程和写作依据。当前 HTTPS 地址用于合成数据联调；项目自有域名、真实学校制度、正式生产运维、机构隐私政策、论文定稿和前端页面仍需按各自工作范围完成。目前没有自动擦除学籍、SSO、GPA 或校园收费等模块。
