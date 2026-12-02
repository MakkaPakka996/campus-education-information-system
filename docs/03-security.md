# 安全设计与验证边界

安全目标对应培养计划中的机密性、完整性和可用性。这里描述已实现机制及实验边界，不代表安全认证或法律合规结论。

## 威胁与控制

| 威胁 / 场景 | 实现 | 验证 |
| --- | --- | --- |
| 匿名访问、伪造角色 | Spring Security 会话、服务层角色检查；无公开注册/提权接口 | 401/403、角色注入测试 |
| 改 ID 查看其他学生或授课班 | 服务层把请求人 UUID 与记录所有者/授课教师核对 | 学生横向越权、跨教师成绩/名册测试 |
| CSRF、会话固定 | 登录与写请求均要求 CSRF；登录更换会话 ID | 真实 Cookie 测试；HTTP 联调 |
| 暴力登录 | DB 原子计数，账号 10 次/15 分钟、IP 30 次/15 分钟 | 限流 429 测试 |
| 数据库泄露直接身份信息 | AES-256-GCM 加密姓名、邮箱、电话、学工号和隐私请求 | 密文不含原文；更换 owner/field 解密失败 |
| 密码数据库泄露 | PBKDF2-HMAC-SHA256，600,000 次，16 字节随机盐 | 哈希前缀与认证测试 |
| 重复选课/超卖/不一致成绩 | 事务、锁、唯一/外键/CHECK、乐观版本 | 最后名额竞争、外键、分数范围、发布原子性 |
| SQL 注入 | 值全部绑定参数；动态表名由白名单选择 | 注入登录失败且表仍存在 |
| JSON 额外字段和大请求 | DTO 验证、拒绝未知字段、64 KiB 请求限制 | role 注入、非法字段、超限请求测试 |
| 事后修改审计/成绩更正历史 | PostgreSQL runtime 仅 SELECT/INSERT 两张历史表 | UPDATE/DELETE/TRUNCATE 权限拒绝 |
| 密钥与备份丢失 | 独立秘密文件；数据库与密钥分别备份 | 恢复数据库后真实登录和解密验证 |

CSRF 发放限额为每 IP 每分钟 60 次。限流是固定窗口，Retry-After 为建议的 60 秒，不保证一分钟后已解除账号窗口。限流仅作基础防护，不能代替边缘 DDoS 防护。反向代理必须覆盖外部传入的转发头，只信任本机/专用代理；默认应用使用真实连接地址，不盲目信任 X-Forwarded-For。多用户共用代理时需按部署环境配置可信代理，否则会共用 IP 限额。

## 个人数据处理

| 数据 | 存储策略 | 访问边界 |
| --- | --- | --- |
| 姓名、邮箱、电话、学工号 | AES-GCM 密文；邮箱与学工号另存带密钥 HMAC 索引 | 个人资料仅本人；教务按职责；教师名册仅必要姓名/学号 |
| 密码 | 单向加盐迭代哈希 | 从不返回；重置后必须改密 |
| 隐私请求内容/答复 | AES-GCM，记录 UUID 和字段作为 AAD | 本人和 ADMIN |
| 选课、成绩、学业更正理由 | 数据库明文业务数据，关系 UUID 化 | 本人/被授权教师/教务；底层仍需磁盘与备份保护 |
| 登录名、角色、关系 UUID、时间、HMAC | 数据库可见的元数据 | 登录名不要用身份证、手机号或邮箱 |
| 审计 | 操作类型、主体 UUID、对象 UUID、结果、时间 | ADMIN；无密码、令牌和直接个人字段 |

加密格式为 `v1:` 加 Base64(nonce 12 字节 + ciphertext + GCM tag 16 字节)。AAD 是 `campus:v1:<owner UUID>:<field>`，防止把一个人的某字段密文替换到另一个人或字段。密文随机化，同一明文不产生固定密文。HMAC-SHA256 使用独立 32 字节密钥并区分用途；输入 trim 后转小写，用于唯一性和限流，不提供模糊搜索。

密钥来自 APP_ENCRYPTION_KEY 与 APP_LOOKUP_KEY，必须分别为 32 字节随机数的 Base64，且不能相同。程序缺少有效密钥会拒绝启动。不要用测试配置里的固定密钥存储实际数据，也不要删除密钥后对旧数据库重新生成。

个人导出是授权后生成的明文 JSON，不是加密备份。前端应提醒用户妥善保存下载文件，不能公开分享。

当前 v1 没有在线密钥轮换命令。轮换需维护窗口：保留旧密钥，使用受控迁移解密后以新密钥重加密，并重建全部 HMAC 索引、检查唯一性，完成恢复演练再切换。直接改环境变量会使旧数据不可读/无法正确查重。密码哈希编码器带版本前缀，为将来迁移保留标识。

## 数据库与部署边界

迁移账号 edu_owner 拥有 schema，运行账号 edu_app 没有 SUPERUSER/CREATEDB/CREATEROLE/DDL 能力。edu_app 不能读取 Flyway 历史，不能修改或删除 audit_event 和 grade_revision。数据库超级用户只用于初始化和受控运维；API 容器仅收到 runtime 凭据。

本方案没有 PostgreSQL RLS。若应用进程、运行数据库凭据或密钥同时泄露，攻击者能绕过应用层对象授权；运行账号仍能修改普通业务表，也能插入伪造审计行。因此“只追加权限”不是不可抵赖审计，应在真实机构中另接远端审计/WORM、密钥管理、最小运维访问和告警。

H2 演示没有 PostgreSQL 的角色隔离，不能用它证明 DBMS 权限保护。Docker API 以非 root、只读根文件系统运行，数据库不向宿主机发布端口。默认仅 localhost 的 HTTP 用于本机联调；生产必须设置 prod profile、TLS、安全 Cookie、真实前端白名单和可信反代。

API 不接收上传文件或任意远程 URL；未实现 MFA、SSO、邮件找回、学籍删除自动化、审计长期归档和容量压测。审计保留期、个人数据法律依据、机构联系人与隐私告知正文应由实际机构确定。项目中的隐私说明是用途示例。

## 研究与实现依据

- [NIST FIPS 184：IDEF1X](https://nvlpubs.nist.gov/nistpubs/Legacy/FIPS/fipspub184.pdf)：主键迁移、标识关系与基数表达；本项目用双图表达实体关系。
- [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)：Cookie 会话下的写请求令牌、登录后重新获取令牌。
- [OWASP Password Storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html)：加盐慢哈希；本项目采用 PBKDF2 的已测试配置。
- [OWASP Session Management](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html)：会话 ID 轮换、Cookie 保护与生命周期。
- [Spring Boot 4 迁移说明](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide)：模块化 starter 与 Jackson 3。
- [OSV 批量查询协议](https://github.com/google/osv.dev/blob/master/docs/api/post-v1-querybatch.md)：对解析后的 Maven runtime 坐标进行漏洞匹配；并不覆盖未知漏洞或容器 OS。

研究引用只用于说明设计来源；毕业论文仍需按学校格式核对版本、页码、引用日期，并由作者理解、复现实验。
