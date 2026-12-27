# ADR-001：透明可信「银发陪诊」履约追踪与医疗物件存证平台架构决策

> 日期：2026-12-27  
> 项目代号：`silver-escort-platform`

## 1. 核心目标与民生痛点定位

- **解决的真实民生痛点**：针对杭州等老龄化程度高的大城市独居/高龄老人就医场景，破解“异地子女看不到就诊进度”“陪诊员资质鱼龙混杂与中途加价”“医保卡、身份证、病理切片等重要医疗物件交给陌生人易丢失扯皮”三大非临床信息化痛点。
- **零深医学壁垒 & 合规红线**：系统专注就诊流程透明协助、履约监控与物件交接存证，不提供医学诊断、处方建议或代挂号黄牛服务。
- **求职与工程目标**：面向 Java 后端 / 医疗信息化 / 医院信息科求职与本科毕设，突出易掌控、高含金量的经典工程能力（状态机、乐观锁并发抢单、一次性交接码防并发、SHA-256 防篡改存证链、SSE + 增量拉取多端兼容、操作审计与幂等）。

## 2. 技术选型与多端统一接口策略

| 模块 | 目录 | 技术栈 | 核心职责 |
|---|---|---|---|
| **统一后端** | `backend/` | Java 21 + Spring Boot 3.4 + **MyBatis-Plus / MyBatis** + MySQL 8 + Flyway + Spring Security (JWT) + SSE + SpringDoc OpenAPI 3 | 统一 `/api/v1/**` REST API（账号密码登录 + 微信 `code2Session` 登录签发同构 JWT）、三角色 RBAC 与数据隔离防越权、陪诊员资质审核与拉黑、乐观锁防并发抢单、强契约履约状态机、重要物件双确认 + `SHA-256` 防篡改存证链、透明增项二次确认、定时异常巡检、图片上传与审计幂等 |
| **平台管理台** | `admin-web/` | Vue 3 + TypeScript + Vite + Element Plus | 陪诊员资质审核与黑名单、全局订单与超时告警监控、物件交接 `SHA-256` 一键验链面板、纠纷仲裁与杭州三甲样本数据演示 |
| **移动端双端** | `client-uniapp/` | **uni-app（Vue 3 + Vite）** | 一套代码同时编译 **H5 手机端（免备案浏览器演示）** 与 **微信小程序**；覆盖家属端（下单、SSE/增量实时盯进度、扫码/输码确认物件、审批增项、评价）与陪诊员端（抢单大厅、到院签到、节点拍照打卡、物件收还登记） |
| **基础设施** | 根目录 | `docker-compose.yml`（MySQL 8.0 + Redis 7.4） | 本地 `127.0.0.1:3307` 与 `6379` 一键拉起；测试环境使用 H2 `MODE=MySQL` + Flyway 离线可跑通 |

## 3. 核心数据模型（9 张 Flyway 迁移表 + 审计/幂等）

1. `users`：账号、密码哈希、微信 OpenID、显示名、角色（`FAMILY`/`ESCORT`/`ADMIN`）、启用状态
2. `escort_profiles`：陪诊员实名、脱敏证件号、资质证书编号/照片、审核状态（`PENDING`/`APPROVED`/`REJECTED`/`BLACKLISTED`）、服务单数、评分
3. `elder_profiles`：老人照护档案（姓名、年龄、脱敏手机号、紧急联系人、非医学照护标签如轮椅/听力/方言）
4. `escort_orders`：陪诊订单主表（医院与院区、套餐类型、预约时间、基础金额 `DECIMAL(10,2)`、增项总额、总金额、状态机、乐观锁 `version`、评分与评价）
5. `order_milestones`：履约节点时间轴（`ARRIVED`/`ELDER_MET`/`REGISTERED`/`EXAM_ASSIST`/`PHARMACY_DONE`/`ESCORT_FINISHED`、时间戳、照片 URL、照片 `SHA-256`、备注）
6. `custody_items`：重要物件托管表（`MEDICAL_INSURANCE_CARD`/`ID_CARD`/`MEDICAL_RECORD`/`PATHOLOGY_SLIDE`/`IMAGING_FILM`、状态 `PENDING_HANDOVER`/`IN_CUSTODY`/`RETURNED`、一次性交接核销码、归还核销码、版本号 `version`）
7. `custody_chain_logs`：**防篡改存证链**（`order_id`、`item_id`、`seq_no`、`action`、`actor_user_id`、`photo_sha256`、`prev_hash`、`current_hash`、`created_at`）
8. `order_extra_charges`：增项/超时费用申请（原因、金额、状态 `PENDING`/`APPROVED`/`REJECTED`、审批人、时间）
9. `order_alerts`（超时/停滞/未还物件异常告警）+ `audit_logs` + `idempotency_records`

## 4. 三阶段里程碑与 Swarm 互斥切片

- **阶段 1（后端核心 + 单测 + L1/L2 双审）**：`backend/**` 完整实现 6 大模块、Flyway 迁移、MyBatis-Plus/XML、SSE + 增量拉取、文件上传、定时巡检、JUnit 5 单测与变异验证。
- **阶段 2（Vue 3 管理台 + uni-app 双端演示）**：`admin-web/**` 与 `client-uniapp/**` 并行开发并接入统一后端，内置杭州演示数据（浙一/浙二/邵逸夫/省人医样本）。
- **阶段 3（全链路联调 + 演示与面试讲稿）**：联调验收与面试深挖 Q&A 文档沉淀。
