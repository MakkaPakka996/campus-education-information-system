# 启动、部署、备份与恢复

## 运行方式

需要 Java 21、Maven 3.9+、Python 3.10+；PostgreSQL 模式另需 Docker Engine 与 Compose。脚本在 macOS/Linux 的 Bash 下运行；Windows 可用 WSL。所有命令从项目根目录执行。

```bash
bash scripts/build.sh
bash scripts/docker-up.sh
python3 scripts/seed-demo.py --env-file .local/compose.env
```

build 执行 H2 测试并打包。docker-up 在缺少配置时生成独立随机密钥和数据库密码，流式构建最小镜像上下文，启动 PostgreSQL、一次性迁移服务和 API。首次镜像拉取需要网络。访问 `http://localhost:8085/health` 确认 UP，再运行 seed。Compose 返回 started 不代表 Java 启动已完成。

合成数据创建后，账号密码位于 `.local/demo-accounts.json`；五个账号分别为 admin、registrar、teacher、student、student2，全部使用随机密码，seed 已完成初始密码轮换。此文件仅用于本机演示，禁止进入交接包。没有固定 admin/admin123 密码。

可省去 Docker 使用 H2：`bash scripts/run-demo.sh`。这是前台进程，Ctrl+C 停止。另开终端运行 `python3 scripts/seed-demo.py --env-file .local/demo.env`。两种方式默认同为 8085，不能同时启动；不同数据库不要共用同一份演示账号凭据文件，可通过 seed 的 `--credentials` 参数单独指定。

种子脚本只对新演示数据库执行一次，检测已有凭据文件即退出，避免重复污染数据。中途失败会保留已生成的凭据便于排查，不应直接删除生产数据重试。若要全新演示，应另建工作目录/Compose project/数据卷，生成与新库配套的新密钥。

```bash
# 查看本项目状态；不会操作其他项目
 docker compose --env-file .local/compose.env ps
# 停止服务并保留数据卷
 docker compose --env-file .local/compose.env down
# 后续恢复服务
 docker compose --env-file .local/compose.env up -d --no-build
```

不要添加 `down -v`，该选项会删除数据卷。不要删除 `.local/compose.env` 后直接连接旧数据卷：数据库密码初始化仅在新卷执行，旧密文也仍依赖原密钥。

## 配置与发布

| 配置 | 作用 |
| --- | --- |
| APP_ENCRYPTION_KEY / APP_LOOKUP_KEY | 分别为 Base64 32 字节独立随机密钥 |
| DB_URL / DB_USER / DB_PASSWORD | runtime 数据库连接；DB_USER 为 edu_app |
| MIGRATION_URL / MIGRATION_USER / MIGRATION_PASSWORD | 只供 `java -jar ... migrate` 使用，绝不注入 API |
| BOOTSTRAP_LOGIN / BOOTSTRAP_PASSWORD | 没有 ADMIN 时创建首个管理员；首次修改后移除部署侧初始密码 |
| ALLOWED_ORIGINS | 逗号分隔的精确前端 Origin；禁止 `*` |
| PORT / BIND_ADDRESS | 默认 8085 / 127.0.0.1；容器内为 0.0.0.0 |
| SPRING_PROFILES_ACTIVE | demo、postgres、prod |
| COOKIE_SECURE | 本机 HTTP false；prod profile 强制 true |

production 不能直接照搬本机 HTTP。使用 TLS 反代、prod profile、真实同站前端域名和独立秘密存储。若数据库跨主机，DB_URL 使用 `sslmode=verify-full` 和受信任证书；Docker 本机隔离网络仅适合演示。不要把数据库或调试端口发布到公网。

发布先备份数据库及匹配密钥，在副本运行迁移和测试。当前三步迁移是建业务表、建会话表、授 runtime 权限；以后只能追加迁移，不能修改已在真实数据库执行的迁移内容。业务数据和 Flyway checksum 要保持一致。

## 备份

以下命令从运行中的本项目数据库生成备份。会话表只保留结构和权限，排除活跃会话数据；恢复后用户应重新登录。

```bash
umask 077
mkdir -p .local/backups
docker compose --env-file .local/compose.env exec -T db \
  pg_dump -U postgres -d campus -Fc \
  --exclude-table-data=public.spring_session \
  --exclude-table-data=public.spring_session_attributes \
  > .local/backups/campus.dump
```

将备份存入机构授权的加密存储，并独立保护相应 APP_ENCRYPTION_KEY、APP_LOOKUP_KEY。仅保存数据库不能恢复加密信息；同一目录一起泄露也会降低保护效果。备份包含学业数据、密码哈希等，字段加密不等于备份整体加密。

## 恢复演练

只对新建的空数据库执行恢复，先保留原库，不在唯一生产副本试验。目标集群先建立 edu_owner、edu_app 两个角色（密码由目标环境另行设定），再创建 owner=edu_owner 的库。例：

```bash
docker compose --env-file .local/compose.env exec -T db \
  createdb -U postgres -O edu_owner campus_restore
docker compose --env-file .local/compose.env exec -T db \
  pg_restore -U postgres -d campus_restore --exit-on-error \
  < .local/backups/campus.dump
```

在目标库撤销 PUBLIC CONNECT/CREATE，授 runtime CONNECT/USAGE，检查表 ACL；数据库级权限不包含在单库 dump 的恢复范围中。把独立验证实例的 DB_URL 指向恢复库，使用备份对应密钥，依次验证 health、登录、解密本人资料、课程/成绩数量、历史记录、runtime 拒绝 DDL/审计修改，再决定切换。

自动验证：`python3 scripts/test-postgres.py` 会创建随机命名的一次性 PostgreSQL 容器，对隔离库运行完整测试，检查 runtime 权限，dump/restore 到新库，比较九张表的行数和内容摘要，并用真实 HTTP 登录读取恢复后的加密邮箱。测试脚本的 dump 排除了整个会话表，因此会重建空会话表和授权；上述人工备份命令保留空表结构，无需重建。

## 运维限制

会话每 10 分钟清理过期记录，限流桶每小时清理 24 小时前记录。审计和隐私请求没有自动长期保留/删除策略；由机构确定后通过专门维护账号执行。不要给予 runtime 删除审计权限来完成清理。

管理员忘记唯一管理员密码时，本版本没有邮件找回或自动后门；应由受控运维验证身份后在维护窗口重置，不能重新设置 BOOTSTRAP_PASSWORD 来覆盖已有账号。非管理员可通过管理界面重置。

没有执行生产负载压测、真实网络入侵测试、容器 OS 全量漏洞扫描或灾难恢复时间承诺。已完成验证见 [测试报告](06-test-report.md)。
