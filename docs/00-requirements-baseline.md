# 已确认的毕业项目需求基线

2026-11-29，用户转述导师 Victor Skakun 的回复：

> 13:27 Hello. Your task is the educational information system. Probably I made a mistake in the plan.
> 13:29 So, forget about the conference support system.

## 结论与依据

课题是具有个人数据保护能力的教育机构信息系统后端。培养计划中的 conference management 已被导师明确纠正，不再作为需求。旧会议草案封存在 archive 中，不参与当前构建。

用户负责 Zhang KaiLin 的后端部分，指定 Spring Boot，委托本项目设计实现；Xia Ruichao 负责前端。以下具体模块是实现设计，不能表述为导师逐项指定。

## 培养计划的八项要求

| 编号 | 要求 | 对应交付 |
| --- | --- | --- |
| R1 | 研究业务领域和数据库安全 | 需求、威胁模型及研究依据 |
| R2 | 研究 Web 编程、数据访问与保护 | 架构与安全设计 |
| R3 | 使用 IDEF1X 信息建模 | IDEF1X 图、数据字典 |
| R4 | 在选定 DBMS 中实现数据库 | PostgreSQL 迁移脚本 |
| R5 | 利用 DBMS 保护数据 | 分离数据库账号、权限、约束、备份恢复 |
| R6 | 设计服务端 API 与业务逻辑 | OpenAPI 与业务规则 |
| R7 | 编程实现后端 | Spring Boot 源码、启动部署材料 |
| R8 | 防御常见威胁 | 权限、会话、CSRF、加密、限流、审计与测试 |

## 本次设计的业务边界

校园教务方向：账号与权限、学生和教师档案、院系班级、课程、学期与开课、选退课、成绩录入与发布、更正留痕、个人资料访问和隐私请求。

使用管理员 ADMIN、教务人员 REGISTRAR、教师 TEACHER、学生 STUDENT 四种角色。系统不开放自行注册学籍；账号由管理员创建，学生和教师档案由教务人员建立。

不将校园缴费、宿舍、图书馆、考勤、人事工资、统一身份认证接入等扩展到本次实现。具体成绩换算规则没有原文依据，采用 0–100 分数，不擅自定义学校 GPA 算法。

## 分工和交接

Zhang KaiLin 交付数据库、后端 API、业务规则、个人数据保护、安全测试和部署资料。Xia Ruichao 根据接口契约设计 Figma 和前端，完成页面、交互、浏览器端显示与联调。双方共享数据库模型及权限、错误码和会话协议。

培养计划还安排论文及答辩材料；本项目的工程资料和真实测试记录可作为写作依据，不能替代导师对论文格式、研究贡献和最终送审版本的审核。

## 原始来源

- Master plan Zhang KaiLin.doc，全文提取副本 docs/source/zhang-plan.txt。
- Master plan Xia Ruichao.doc，全文提取副本 docs/source/xia-plan.txt。
- 2026-11-29 用户转述的导师消息。本地不持有原始聊天导出。

研究周期按原计划至 2027-06-30；后端编程阶段至 2027-02-28，安全阶段至 2027-05-30。历史日期不表示任务已经完成。
