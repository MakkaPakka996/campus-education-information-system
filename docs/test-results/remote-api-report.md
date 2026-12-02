# 远程 HTTPS API 验证

验证时间：2026-12-02（Europe/Minsk）

服务地址：`https://177-3-34-55.sslip.io`

远程环境运行 Ubuntu 24.04、Docker、PostgreSQL 17、Spring Boot 4.1.3 和 Caddy。HTTP 请求自动跳转到 HTTPS。会话 Cookie 同时带有 Secure、HttpOnly 和 SameSite=Lax 属性。

## 数据结果

- 管理员和教务客户端通过远程 HTTPS API 创建了 18 个学生账号和对应档案。
- 原有 2 条学生档案保留，最终 API 分页总数和数据库直接计数均为 20。
- 新数据仅使用 Demo 姓名、`example.test` 邮箱和随机初始密码。
- 数据创建过程没有使用 SQL 插入或绕过业务权限。

## 接口结果

- 四角色登录、课表、选课、成绩草稿、发布、更正、个人数据导出和退出回归通过。
- 43 个 OpenAPI 路径可访问。
- 38 项认证、授权、CSRF、CORS、输入边界和缓存检查通过，0 项失败。
- PostgreSQL 5432 仅位于 Docker 内网，Java 8085 仅绑定服务器回环地址。

这是合成数据联调验证，不包含真实学生信息、浏览器页面验收或负载测试。
