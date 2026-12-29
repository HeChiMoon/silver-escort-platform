# 面试深挖：银发陪诊

## 1. 核心架构与选型权衡

**问：为什么不拆微服务？** `backend/src/main/java/com/silverescort/` 按 `auth`、`profile`、`order`、`custody`、`charge`、`ops`、`security` 分包，一个 Spring Boot 进程和一个 MySQL（Flyway V1–V3 共 13 张表，V3 新增 `order_messages` 与 `order_dispute_evidences`）。物件核销、订单状态、金额和审计在同库落地，无需引入跨服务分布式事务与消息补偿；代价是共享故障域，且进程内 SSE 不能直接跨实例广播。设计理由见 [ADR-001 / ADR-002](architecture-decisions.md)。

**问：为什么 MyBatis-Plus 和 XML 共存？** `order/OrderService.java` 用 `LambdaQueryWrapper` 表达列表筛选和游标查询；`OrderAtomicMapper.xml` 把抢单条件集中到同一条 `UPDATE`，`CustodyAtomicMapper.xml` 显式控制核销及加锁查询，`OpsPatrolMapper.xml` 写巡检反连接与文件引用聚合。框架减少 CRUD 样板，XML 让并发不变量可直接审查。

**问：为什么 uni-app 双端，合规边界在哪？** `client-uniapp/package.json` 提供 `build:h5` 与 `build:mp-weixin`，一套 Vue 页面和 API 层同时服务家属与陪诊员。系统只协调非临床陪诊、资质准入、履约进度、费用确认和物件记录，不做诊疗、处方、代挂号或真实支付清算；本地演示仅用合成数据。

## 2. 并发、一致性与防暴破限流

**问：十线程同时抢同一单怎样只赢一个？** `OrderWorkflowAndConcurrencyIntegrationTest.java` 用 10 线程与闩锁制造竞争。`EscortOrderEntity` 声明 `@Version`，但抢单不靠隐式更新，而由 `OrderAtomicMapper.xml` 执行 `WHERE id = #{orderId} AND status = 'PENDING' AND escort_user_id IS NULL AND version = #{expectedVersion}`，同条语句分配陪诊员、改状态并递增版本，失败映射为 `ORDER_ALREADY_TAKEN`（HTTP `409` / `40902`）。

**问：六位码为何不会被消费两次，又如何防暴力枚举？** `CustodyAtomicMapper.xml` 的核销语句同时约束物件 ID、订单 ID、当前状态、码值、有效期与版本，成功原子清空码和到期时间（无效/过期/已消费返 `40906`）；完单守卫对未归还物件返回 `UNRETURNED_CUSTODY_ITEMS`（`40904`）。阶段 4A 新增 `RateLimitService` + `EphemeralStore`，按 `(orderId, itemId, userId)` 维度在 5 分钟内错误核销 5 次即锁定 10 分钟并返回 `42901`（登录失败与下单频率限流返 `42900`）。Redis 模式用 Lua 原子计数，离线或 Redis 不可用时无缝降级 JVM `InMemoryEphemeralStore`（生产多实例共享限流状态需部署 Redis）。

**问：业务提交后，幂等响应没记下来怎么办？** `ops/IdempotencyService.java` 用 `REQUIRES_NEW` 独立事务管理记录；处理中记录持 2 分钟短租约，已完成同请求回放响应，不同请求禁止复用键。业务成功而完成态落库失败时标记 `UNCERTAIN`，24 小时内拒绝自动重跑；完成更新带 `PROCESSING` 条件栅栏并检查 `updated != 1`，否则抛 `IDEMPOTENCY_CONFLICT`。

**问：为什么增项汇总不写成 `total_amount = base_amount + extra_amount + delta`？** MySQL 单表 `UPDATE` 的 `SET` 子句通常从左到右求值，若前面已更新 `extra_amount`，后写表达式会重复加一次 `delta`（H2 `MODE=MySQL` 可能掩盖该差异）。`ExtraChargeAtomicMapper.xml` 使用 `SET extra_amount = extra_amount + #{deltaAmount}, total_amount = total_amount + #{deltaAmount}` 各读本列旧值，并由真实 MySQL 8 冒烟直接断言总额等于基础费加 50 元。

## 3. 资源安全、存证链与纯 Java PDF

**问：为什么彻底下线 URL `?token=`，改用单资源短时效 Ticket？** 阶段 2 复审指出 URL 携带长效 JWT 易经反代日志、浏览器历史或 HAR 泄露后全局复用。阶段 4A 新增 `ResourceTicketController` / `ResourceTicketService`（`POST /api/v1/auth/resource-tickets`），在完成订单/文件对象级 IDOR 校验后签发绑定 `(userId, role, resourceType, resourceId)` 的 32 字节随机短票据：`ORDER_STREAM` 30 秒有效且用 `getAndDelete` 一次性消费（重放返 `40103`）；`FILE` / `EVIDENCE_PDF` 60 秒有效且单资源绑定（错文件返 `40103`）。`JwtAuthenticationFilter` 已彻底移除 `?token=` 解析。

**问：锁什么、哈希什么、能证明什么？** `custody/CustodyChainService.java` 先锁 `escort_orders` 订单行再锁该单尾块（`FOR UPDATE`），以 `(order_id, seq_no)` 唯一约束兜底；`recorded_at_ms` 毫秒整数避免时间精度漂移，规范串用 `长度:内容|` 防止分隔符碰撞；验链正反交叉比对物件与链块以识别缺块、孤块与尾块删除。它面向履约争议提供本地完整性检查，不是区块链或司法公证。

**问：纯 Java PDF 存证报告为什么选 PDFBox 而不选无头浏览器？** `EvidencePdfService` 采用 `Apache PDFBox 3.0.3` 直接生成中文报告，省去 Chromium 镜像体积与内存开销，并自动探测 CJK 字体；`EvidencePdfController` 返回 `X-Content-Type-Options: nosniff`，写入 `EVIDENCE_PDF_EXPORTED` 审计日志，并将实时 `SHA-256` 链验签结论盖入报告。同样明确边界：本地完整性快照，非司法公证。

**问：JWT 无状态，拉黑为什么不必等它过期？文件防越权怎么闭环？** `JwtAuthenticationFilter` 验签后重读用户与陪诊员状态，`OrderAccessHelper` 执行角色、资质和归属校验，区分未审核 `40302` 与拉黑 `40303`（即时停权指后续请求重新授权）。文件上传校验图像魔数与 SHA-256；`OrderMessageService.addEvidence` 强制校验 `/api/v1/files/` 前缀与单段合法文件名，`OpsPatrolMapper.findOrderIdsReferencingFileUrl` 同步纳入 `order_dispute_evidences.photo_url`，不额外建文件权限表即可保持对象级授权闭环。

**问：演示密码与外链应该怎样处理？** URL `?token=` 已在后端、`admin-web`（`authenticated-url.ts` / `ticket-cache.ts`）与 `client-uniapp`（`http.ts`）全面清除。`admin-web` 对文件名单次 `decodeURIComponent` 并拦截 `/`, `\`, `.`, `..`；`client-uniapp` 允许 H5 空 origin 走相对 `/api` Vite 代理，但 `mp-weixin` 强制显式 origin 并同样拦截 `.`, `..`, `/`, `\` 穿越。诚实边界：`client-uniapp/src/pages/login/index.vue` 仍保留本地演示自动填充，公开发布前必须移除并关闭 `VITE_ENABLE_DEMO`、mock 与种子账号。

## 4. 实时通信与任务治理

**问：初次 SSE 握手成功，为什么异步还会 403？行前消息怎么实时同步？** `SecurityConfig` 单独放行 `DispatcherType.ASYNC` 重派发，原始连接授权仍在 `OrderController` 执行，且通过 `TransactionSynchronization.afterCommit()` 仅在事务提交后推送，防止回滚事件泄露。阶段 4 新增 `ORDER_MESSAGE` 事件广播，每次连接须消耗一枚 30 秒一次性 `ORDER_STREAM` 票据；小程序与降级路径通过 `/milestones/incremental?afterId=` 和 `/messages?afterId=` 游标补拉。

**问：巡检只扫 500 条，后面会饿死吗？** `OpsPatrolMapper.xml` 先以 `NOT EXISTS` 排除该订单同类已有告警再 `LIMIT 500`，防止老告警占满窗口导致新超时订单饿死；定时任务与手动巡检共用该幂等查询。

## 5. 质量与多智能体工程

**问：哪些测试与审查数据可准确引用？** 必须分阶段引用，不能把不同阶段的运行混为一谈：

- **阶段 1 基线**：38/38 H2 MySQL 测试 + 4/4 变异击杀（本地归档 `multi-agent/records/TASK-20261227-01-审查意见.md`）。L2 双审曾捕获链校验遗漏 `RETURN_CODE_ISSUED` / 孤立物件、巡检 `LIMIT 500` 饥饿与幂等 `updated != 1` 缺失。
- **阶段 4A 后端（`d346f9f`）**：41/41 H2 MySQL + Flyway V1/V2/V3 离线测试 PASS；真机 Docker MySQL 8 + Redis 冒烟 PASS；L2 跨厂商双审（DeepSeek + Gemini Neon）发现并修复 `OrderMessageService.addEvidence` 路径前缀绕过（本地归档 `multi-agent/records/TASK-20261228-02-阶段4A审查意见.md`）。
- **阶段 4B 前端与 E2E（`bc66890`）**：`admin-web` Vitest 12/12 + `vite build`；`client-uniapp` Vitest 29/29 + `build:h5` + `build:mp-weixin`；真实 Docker MySQL 8 三端实跑 `start-demo.ps1 -> smoke-e2e.py -> -Stop` PASS（覆盖 43 个 OpenAPI 路径）。DeepSeek 独立只读复审两端共拦截 8 个 P1（Slice A 3 项：percent-decode 路径穿越、Firefox/Safari PDF 锚点清理、演示登录门控；Slice B 5 项：H5 空 origin 代理中断、`..` 路径穿越、纠纷举证就地 reload、Windows UTF-8 `???` 乱码、Vue 模板 `\uXXXX` 字面量），全部修复后二次复审 PASS（0 P0 / 0 P1，本地归档 `multi-agent/records/TASK-20261228-03-阶段4B审查意见.md`）。
- 注：`multi-agent/records/` 已按工程约定写入 `.gitignore` 仅本地留痕，不作为远端仓库发布物。

## 6. 简历 STAR 模板

| 场景 | S / T | A | R（只引用已核实的证据） |
| --- | --- | --- | --- |
| Java 后端岗 | 高并发抢单、重试重放与 6 位核销码暴破风险 | 条件更新 `@Version`、幂等 `UNCERTAIN` 栅栏、单资源短 Ticket（移除 `?token=`）与 `42901` 五次失败锁定 | 10 线程抢单唯一赢家；阶段 4A 41/41 离线测试与真实 MySQL/Redis 冒烟通过 |
| 医疗信息化岗 | 家属不在场，物件流转、增项与纠纷难追溯 | 双确认交接码、`40904` 完单守卫、四区块 `SHA-256` 验链、PDFBox 3.0.3 中文报告与纠纷照片举证 | 导出 `%PDF-` 报告并写 `EVIDENCE_PDF_EXPORTED` 审计；明确非临床、非公证边界 |
| 全栈与毕设答辩 | 一套后端需同时支撑管理台、H5 与微信小程序 | `ORDER_MESSAGE` SSE + `afterId` 游标、`sep:custody:v1` 二维码核销、短票据双端构建 | 管理台 Vitest 12/12、移动端 29/29、H5/`mp-weixin` 编译与真实三端 43 路径 E2E 全绿 |
