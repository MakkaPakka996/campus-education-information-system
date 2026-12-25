# 给 Xia Ruichao 的前端交接

项目是教育机构信息系统。Zhang KaiLin 的后端已提供教务业务和个人数据保护。你负责页面、路由、交互、表单校验、权限菜单和浏览器显示；接口权限始终由服务端最终判断。

共享联调后端为 `https://177-3-34-55.sslip.io`，已有 20 条纯合成学生档案。本机后端仍可按根目录 README 运行在 `http://localhost:8085`。前端推荐运行在 `http://localhost:5173`，并用 Vite 将 `/api` 代理到共享 HTTPS 地址，再将客户端 baseUrl 设为 `''`。这样浏览器将会话视为同源请求，避免 `SameSite=Lax` Cookie 在跨站 fetch 中被丢弃。

```bash
CAMPUS_API_TARGET=https://177-3-34-55.sslip.io npm run dev
```

共享环境的演示凭据单独保管，不在 Git 中。`student03` 至 `student20` 保留 `mustChangePassword=true`，可用于实现首次登录改密页面。不要在浏览器存储、截图或代码中固定这些随机密码。

契约文件：[OpenAPI](openapi.json)、[真实合成数据响应](api-examples.json)、[Fetch 客户端](../frontend-example/campus-client.mjs)。共享在线文档为 `https://177-3-34-55.sslip.io/docs`，JSON 为 `/api-docs`。Map 返回值的字段细节以本文和示例为补充；不能只依据 Swagger 自动生成的泛型对象推断页面字段。

## 首先接通登录

1. `GET /api/v1/auth/csrf`，始终 `credentials: 'include'`。返回 `{headerName:'X-CSRF-TOKEN', token:'...'}`，浏览器保存 HttpOnly 会话 Cookie。
2. `POST /api/v1/auth/login`，`Content-Type: application/x-www-form-urlencoded`，表单 `loginName`、`password`，携带上述 CSRF Header。
3. 登录成功返回本人 `{id,loginName,role,enabled,mustChangePassword,fullName,email,phone}`。再次请求 csrf，因为会话和 CSRF 都已经更新。
4. 若 `mustChangePassword=true`，进入改密页，POST `/auth/password`，JSON `{currentPassword,newPassword}`；新密码 12–128 字符。成功 204，所有会话失效，回登录页。
5. 正常登录后 GET `/me` 恢复刷新页面后的身份；不要在 localStorage 存密码、Cookie 或 CSRF。
6. 退出 POST `/auth/logout`，CSRF 必填，成功 204。

示例：

```js
import { createCampusClient } from './campus-client.mjs';
const api = createCampusClient(''); // Vite proxies /api to the shared HTTPS backend.
const me = await api.login(loginName, password);
if (me.mustChangePassword) {
  // 显示强制改密页，成功后重新登录。
}
const page = await api.offerings({ page: 0, size: 20 });
await api.enroll(page.items[0].id);
```

Swagger 页面使用浏览器自身 Cookie。先调用 csrf，把 token 填进 Authorize 的 csrf 项，再调用登录；登录后获取新 token 并更新 Authorize。Cookie 项不能用浏览器 JavaScript 任意写入，保持浏览器自动管理即可。正式产品不暴露 Swagger，prod profile 已关闭。

## 页面与接口映射

下表路径省略统一前缀 `/api/v1`。

| 页面/角色 | 读取 | 写入与交互 |
| --- | --- | --- |
| 登录/所有人 | GET `/auth/csrf`, GET `/me` | POST `/auth/login`, `/auth/password`, `/auth/logout` |
| 我的资料/所有人 | GET `/me`, `/privacy-notice` | PATCH `/me/contact` `{email,phone}` |
| 账号管理/ADMIN | GET `/admin/users` | POST 创建；PATCH `/{id}/enabled`；POST `/{id}/reset-password`；PATCH `/{id}/name` |
| 院系/教务 | GET `/academic/departments` | POST；PUT `/{id}` |
| 班级/教务 | GET `/academic/classes` | POST `{departmentId,code,name,entryYear}` |
| 学期/教务 | GET `/academic/terms` | POST `{code,name,startsOn,endsOn,enrollmentOpensAt,enrollmentClosesAt}` |
| 课程/教务 | GET `/academic/courses` | POST；PUT `/{id}`，已被开课引用时身份字段冻结 |
| 学生/教务 | GET `/academic/students`, `/{id}` | POST 档案；PATCH `/{id}` `{classId,status}` |
| 教师/教务 | GET `/academic/teachers`, `/{id}` | POST `{userId,employeeNumber,departmentId}` |
| 档案账号下拉/教务 | GET `/academic/accounts?role=STUDENT` 或 `TEACHER` | 返回启用账号；已建档再次提交会 409 |
| 开课与课表/教务 | GET `/offerings`, `/{id}` | POST 新建；PUT `/{id}` 改草稿；DELETE 草稿；POST `/{id}/state` |
| 教师授课列表 | GET `/offerings?mine=true` | 点击进入名册和成绩册 |
| 选课中心/学生 | GET `/offerings?termId=...` | POST `/{id}/enrollments`；前端仅显示 OPEN 的选课按钮 |
| 我的课表/学生 | GET `/me/enrollments` 后按 offeringId GET `/offerings/{id}` | 只显示 ENROLLED 的课表；DELETE `/me/enrollments/{id}` 退课 |
| 名册/授权人员 | GET `/offerings/{id}/roster` | 只显示必要姓名、学号、选课 ID |
| 成绩册/教师 | GET `/offerings/{id}/grades` | PUT `/{id}/grades/{enrollmentId}`；POST `/{id}/grades/publish` |
| 成绩单/学生或教务 | GET `/me/grades` 或 `/academic/students/{id}/grades` | 教务 POST `/academic/grades/{enrollmentId}/corrections` |
| 更正历史/授权人员 | GET `/grades/{enrollmentId}/history` | 只读 |
| 隐私中心/所有人 | GET `/me/export`, `/me/privacy-requests` | POST `/me/privacy-requests` |
| 隐私处理/ADMIN | GET `/admin/privacy-requests` | POST `/{id}/resolution` |
| 审计/ADMIN | GET `/admin/audit-events` | 只读 |

教师本人档案使用 GET `/academic/teachers/{me.id}`；学生本人档案同理。没有独立的工作台统计接口，首版可从角色列表和个人数据展示概览。

## 常用请求结构

账号创建（ADMIN）：

```json
{"loginName":"student001","role":"STUDENT","fullName":"Example Student","email":"student001@example.test","phone":null,"initialPassword":"temporary-password-at-least-12"}
```

账号密码重置 POST `/admin/users/{id}/reset-password`：`{"temporaryPassword":"new-temporary-password"}`。姓名更正 PATCH `/admin/users/{id}/name`：`{"fullName":"Verified Name"}`；管理员应先核实相关隐私请求，再记录答复。

课程：

```json
{"departmentId":"uuid","code":"SEC101","name":"Database Security","description":"Course outline","credits":3.0,"active":true}
```

学生档案：`{"userId":"uuid","studentNumber":"S2026001","classId":"uuid"}`。

开课：

```json
{"courseId":"uuid","termId":"uuid","teacherId":"uuid","section":"A","capacity":30,"meetings":[{"weekday":1,"startPeriod":1,"endPeriod":2,"room":"A101"}]}
```

改草稿 PUT `/offerings/{id}` 只传 `{teacherId,capacity,meetings,expectedVersion}`。状态转换只传 `{status:'OPEN'|'CLOSED'|'ARCHIVED',expectedVersion}`。版本冲突时重新读取并让用户确认，不自动覆盖。

保存新成绩 `{score:88,expectedVersion:-1}`。已存在草稿用其 version（可以是 0）；未评分时成绩册中的 score/version 为 null，不要把 null 当 0 分。发布后成绩 version 增加。更正 `{score:90,expectedVersion:1,reason:'Verified marking correction'}`，原因长度 5–1000。

隐私请求 `{type:'CORRECTION'|'ERASURE',details:'...'}`；处理 `{status:'FULFILLED'|'REJECTED',response:'...'}`。界面必须明确“提交删除申请”不等于“已删除学籍”；只有管理员核实处理结果后才标记完成。

## 返回与错误约定

列表返回 `{items:[],page:0,size:20,total:123}`。page 从 0 开始，size 1–100。UUID 是字符串；日期为 `YYYY-MM-DD`，时间为带偏移的 ISO 8601（通常 UTC）。前端以用户时区显示瞬时时间，提交时用 `toISOString()`；星期/节次按教务定义，不能转换时区。金额未涉及，学分和成绩为 JSON number。

开课返回包括 `id,courseId,termId,teacherId,section,capacity,status,version,courseCode,courseName,credits,teacherName,enrolledCount,meetings`。名册 items 包括 `enrollmentId,studentId,status,fullName,studentNumber`。成绩册再含 `score,version,publishedAt`。个人选课返回 `id` 是 enrollmentId，不是 offeringId；成绩记录用 enrollmentId 作为主键。

错误返回 `{code,message,fields,requestId,timestamp}`。用 code 做中文提示，message 可作开发调试兜底；反馈故障时提供 requestId。验证错误只列字段名，不回显用户输入。

| HTTP / code | 前端处理 |
| --- | --- |
| 401 / UNAUTHENTICATED、SESSION_REVOKED | 清除当前身份，回登录 |
| 401 / INVALID_CREDENTIALS | 统一提示账号或密码错误 |
| 403 / PASSWORD_CHANGE_REQUIRED | 强制改密页 |
| 403 / CSRF_INVALID | 重新获取 CSRF，提示用户重新提交；不盲重放写请求 |
| 403 / FORBIDDEN | 禁止操作，不能仅靠隐藏菜单处理 |
| 404 / NOT_FOUND 或 HTTP_404 | 对象/路径不存在，刷新列表 |
| 409 / VERSION_CONFLICT | 重新加载，展示冲突 |
| 409 / OFFERING_FULL、ALREADY_ENROLLED、TIMETABLE_CONFLICT | 选课失败原因 |
| 409 / ENROLLMENT_CLOSED、OFFERING_IMMUTABLE、COURSE_IN_USE | 该阶段禁止变更 |
| 409 / MISSING_GRADES、GRADE_PUBLISHED、UNPUBLISHED_GRADES | 根据成绩状态引导处理 |
| 409 / DATA_CONFLICT | 代码、邮箱、学号等重复或关联约束冲突 |
| 400 / VALIDATION_ERROR、INVALID_REQUEST | 标注 fields 或检查 JSON 格式 |
| 413 / PAYLOAD_TOO_LARGE | 缩减请求，最大 64 KiB |
| 429 / RATE_LIMITED | 停止连续重试，显示稍后再试 |

联调验收顺序：登录与改密 → ADMIN 建账号 → REGISTRAR 建档和开课 → STUDENT 选课 → REGISTRAR 关闭 → TEACHER 录入并发布 → STUDENT 看成绩 → REGISTRAR 更正 → 检查越权、版本冲突与退出。`scripts/seed-demo.py` 已自动执行该主流程并生成可浏览的数据。

## 阶段二接口变化：动态字段脱敏

阶段二已发布到共享 HTTPS 地址 `https://177-3-34-55.sslip.io`，保留原远程数据库及账号。本机独立阶段二实例为 `http://127.0.0.1:8086`，完整步骤见 [动态字段脱敏](10-dynamic-data-masking.md)。最新 `openapi.json` 从升级后的远程服务导出（44 个路径）；`api-examples.json` 是本机合成数据示例，其 UUID 不可直接用于远程请求。远程验收见 `test-results/remote-data-masking-http.json` 和 `test-results/remote-data-masking-deployment.json`。

账号、学生/教师档案、可选账号、名册与成绩册的个人字段响应增加 `dataVisibility: FULL | MASKED`。管理员日常读取他人资料时，姓名、邮箱、电话、学号/工号按场景返回掩码；本人、教务业务和已授权任课教师名单显示其业务所需的完整值。UUID、登录名、关联关系与成绩仍用于原有业务操作。

编辑页面必须识别 MASKED：不得把展示掩码直接预填并提交保存。管理员/教务有业务需要时，可以在原有允许读取的接口上使用 `disclosure=FULL&purpose=ACCOUNT_SUPPORT`（或 ACADEMIC_ADMINISTRATION / PRIVACY_REQUEST）取得完整字段；这会追加用途审计。本人/教师按 DEFAULT 使用其既有权限即可。用途代码不提升角色或记录访问权。

新增 `GET /api/v1/admin/users/{id}` 供管理员读取单个账号的动态脱敏详情。原列表和教务/名单/成绩册 GET 接口增加可选 disclosure、purpose 参数。原有请求不传参数仍可调用，但个人字段的默认展示语义已有上述变化。

新增错误：400 `UNMASK_PURPOSE_REQUIRED`（FULL 缺用途）、400 `UNMASK_PURPOSE_UNUSED`（DEFAULT 不应带用途）、400 `MASKED_VALUE_NOT_ALLOWED`（提交了展示掩码）。401/403/404 的原有含义保持一致。
