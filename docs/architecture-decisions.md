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

---

# ADR-002：阶段 4 产品深化与生产级安全加固架构决策

> 日期：2026-12-28  
> 状态：已落地（阶段 4A 提交 `d346f9f`，阶段 4B 提交 `bc66890`）
> 前置约束：暂未申请正式微信小程序 AppID（本地/微信开发者工具测试号联调优先）；保留 `ai_agent_healthcare_research` worktree 不清理；不触碰临床诊断/处方/代挂号合规红线。

## 1. 生产安全与防刷加固（Redis + 内存降级 + 短 Ticket 彻底替代 URL `?token=`）

### 1.1 Redis 双模存储策略
- **主存储**：引入 `spring-boot-starter-data-redis`，支持通过 `.env` 灵活配置 `REDIS_PORT`（本机 `6379` 被其他服务占用时可无痛切至 `6380` 或接入现有实例）。
- **无依赖降级**：封装统一底层能力接口（`EphemeralStore`），当 `app.redis.enabled=false`（含 `test` profile 离线 H2 单测）或本地未启用 Redis 时，自动降级为带 TTL 清理的 JVM 并发内存实现，保证 `mvn test` 持续 100% 离线可跑通。

### 1.2 防暴力枚举限流（重点保护 6 位一次性核销码）
| 保护接口 | 限流维度 | 默认阈值 | 触发响应 |
|---|---|---|---|
| `POST /api/v1/auth/login` | IP + `username` | 5 分钟内失败 ≥ 10 次锁定 10 分钟 | HTTP `429` / `42900` |
| `POST /api/v1/orders` | `userId` | 1 分钟内最多 10 次（与幂等键互补） | HTTP `429` / `42900` |
| `confirm-handover` / `confirm-return` | `(orderId, itemId, userId)` | 5 分钟内错误核销 ≥ 5 次临时锁定 10 分钟，杜绝 6 位数字暴力枚举 | HTTP `429` / `42901` |

### 1.3 单资源短时效 Ticket（彻底下线 URL `?token=` 长 JWT）
- **问题根因**：阶段 2 DeepSeek 复审指出 `GET /api/v1/files/*?token=` 与 `GET /api/v1/orders/*/stream?token=` 在 URL 中携带完整长效 JWT，易被反代日志、浏览器历史或 HAR 截获后全局越权复用。
- **目标协议**：
  1. 新增 `POST /api/v1/auth/resource-tickets`（需标准 `Authorization: Bearer <jwt>`），入参 `{ resourceType: "ORDER_STREAM" | "FILE" | "EVIDENCE_PDF", resourceId }`。
  2. 服务端先执行完整权限与对象级 IDOR 校验（`OrderAccessHelper` / `FileStorageService` 归属检查），通过后签发 32 字节随机不透明 `ticket` 存入 Redis/内存并绑定 `(userId, role, resourceType, resourceId)`：
     - `ORDER_STREAM`：**30 秒有效、一次性消费**（`GETDEL` 原子取出即失效）；
     - `FILE` / `EVIDENCE_PDF`：**60 秒有效**，仅限下载对应单个文件或订单 PDF，不可访问任何其他接口。
  3. `JwtAuthenticationFilter` **彻底移除 URL `?token=` 解析**，改为仅在流/文件/PDF 下载端点校验 `?ticket=` 并绑定目标 `resourceId`，同时校验用户启用状态与陪诊员黑名单状态。

## 2. 纯 Java 中文 PDF 医疗物件存证与履约报告

- **技术选型**：`EvidencePdfService` 使用 `Apache PDFBox 3.0.3` 纯 Java 生成中文报告，由 `EvidencePdfController` 提供导出接口，避免无头浏览器依赖与额外 Chromium 部署开销。
- **下载接口**：`GET /api/v1/orders/{orderId}/evidence-report.pdf`（支持 `Authorization: Bearer` 或 `EVIDENCE_PDF` 短 Ticket；严格校验 `OrderAccessHelper.requireOrderAccessible`，返回 `Content-Type: application/pdf`、`Content-Disposition: attachment; filename="escort-evidence-<orderNo>.pdf"`、`X-Content-Type-Options: nosniff`，并写入 `audit_logs` 动作 `EVIDENCE_PDF_EXPORTED`）。
- **报告版式内容**：
  1. 平台合规定位页眉与唯一报告编号、生成时间戳（`Asia/Shanghai`）；
  2. 订单基本信息（医院/院区/引导科室、套餐、透明费用拆解：基础费 + 已批增项 = 总金额、双方脱敏身份）；
  3. 履约节点时间轴（节点时间、备注、照片 `SHA-256` 摘要）；
  4. 重要医疗物件托管台账（物件类型、交接/归还确认时间与核销人）；
  5. **`SHA-256` 防篡改存证链完整区块表与实时验链结论印章**（`VALID` 绿色印章 / `BROKEN` 异常警示 + `seqNo`、`prevHash`、`currentHash`）。

## 3. 陪诊业务闭环深化与 Flyway `V3` 增量迁移

新增迁移脚本 `backend/src/main/resources/db/migration/V3__stage4_product_deepening.sql`（100% 兼容 MySQL 8.0 与 H2 `MODE=MySQL`）：

1. **非临床行前清单与集合沟通表 `order_messages`（表 12）**：
   - 字段：`id`, `order_id`, `sender_user_id`, `sender_role`, `message_type`（`CHECKLIST` / `MEETUP` / `TEXT`）, `content`（≤ 500 字）, `created_at`；索引 `(order_id, id)`。
   - 接口：`GET /api/v1/orders/{orderId}/messages?afterId=0`、`POST /api/v1/orders/{orderId}/messages`（仅下单家属与已承接且未拉黑陪诊员可发，支持行前清单快捷模板如「携带医保卡/既往片子」「门诊大厅西侧电梯口集合」；事务提交后经 SSE 广播 `ORDER_MESSAGE` 事件，小程序支持 `?afterId=` 增量拉取）。
2. **纠纷举证附件表 `order_dispute_evidences`（表 13）**：
   - 字段：`id`, `order_id`, `uploader_user_id`, `uploader_role`, `photo_url`, `photo_sha256`, `caption`, `created_at`。
   - 接口：发起纠纷 `POST /api/v1/orders/{orderId}/dispute` 可附带举证图片列表，或纠纷中补充上传 `POST /api/v1/orders/{orderId}/dispute-evidences`；`GET /api/v1/orders/{orderId}/dispute-evidences` 对订单参与方与管理员可见；`OpsPatrolMapper.findOrderIdsReferencingFileUrl` 同步纳入 `order_dispute_evidences.photo_url` 保持文件对象级授权闭环。
3. **交接/归还核销码二维码闭环**：
   - 统一二维码载荷协议：`sep:custody:v1:<orderId>:<itemId>:<handover|return>:<6位核销码>`；
   - 陪诊员端登记物件/发起归还时在票据卡片同步生成二维码（轻量纯前端 QR 渲染，兼容 H5 与 `mp-weixin` Canvas），家属端扫码自动校验 `orderId`/`itemId` 并填充 6 位核销码一键双确认（仍保留手动输入兜底）。

## 4. 阶段 4 两步拆解（4A 后端先定契约 → 4B 双端并行接入）

| 阶段 | 核心范围 | 验收与门禁标准 |
|---|---|---|
| **阶段 4A（后端底座与契约升级）** | Flyway `V3`、`EphemeralStore`（Redis + 内存降级）、防刷限流、`ResourceTicketService` 与下线 `?token=`、中文 PDF 存证报告导出、`order_messages` 与 `order_dispute_evidences` API | `mvn -f backend/pom.xml clean test` 全绿（新增限流、短 Ticket 一次性消费/防串单、PDF 魔数与文本校验、留言/纠纷举证 IDOR 单测）；变异验证击杀关键安全守卫；L2 跨厂商双审（DeepSeek + Codex 只读）0 个 P0/P1；真机 Docker MySQL 8 + Redis 冒烟通过 |
| **阶段 4B（前端双端全量接入与验收）** | `admin-web`（切短 Ticket、PDF 一键下载、纠纷举证图仲裁对照）+ `client-uniapp`（切短 Ticket、二维码生成与扫码解析、行前清单/集合沟通、纠纷附图、PDF 导出、微信开发者工具测试号配置指引）+ 更新 `scripts/smoke-e2e.py` | `admin-web` 与 `client-uniapp` 类型检查、Vitest、`build:h5` 与 `build:mp-weixin` 全绿；`scripts/smoke-e2e.py` 真机全链路（含短 Ticket 与 PDF 导出）退出码 `0`；DeepSeek 复审 0 个 P0/P1；全仓 `verify-gates.py` 零告警 |

# ADR-003：阶段 5 全栈 Docker 化与统一网关

- 状态：已落地
- 决策：用 Docker Compose 统一编排 MySQL、Redis、Spring Boot、H5 和管理台；MySQL、Redis、backend 只加入私有网络，不暴露宿主端口。
- 决策：用 Nginx 作为唯一入口，`/` 提供 H5，`/admin/` 提供管理台，`/api/` 反代后端，并为订单 SSE 关闭代理缓冲和缓存。
- 决策：生产默认关闭 Swagger、微信 Mock 和演示快捷入口；云端在线演示通过显式环境变量开启，避免演示能力泄漏到严格生产构建。
- 决策：2C2G 约束通过 Compose 内存上限、SerialGC、MySQL 缩小 buffer pool、Redis 48 MB maxmemory 和镜像本地构建/SSH 流式导入策略落实。
- 验收：CI 并行执行后端测试、双前端类型检查/测试/构建、门禁校验和 Compose 配置校验；`scripts/smoke-e2e.py --gateway-url` 覆盖网关静态资源、安全路由、SSE、Ticket、PDF、存证链和订单闭环。
