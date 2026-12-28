# 面试深挖：银发陪诊

## 1. 核心架构与选型权衡

**问：为什么不拆微服务？** `backend/src/main/java/com/silverescort/` 按 `auth`、`profile`、`order`、`custody`、`charge`、`ops` 分包，一个 Spring Boot 进程和一个 MySQL。物件核销、订单状态、金额和审计在同库落地，不需要为当前演示引入跨服务事务、服务发现与消息补偿。代价是统一发布、共享故障域；进程内 SSE 订阅也不能直接跨实例广播。

**问：为什么 MyBatis-Plus 和 XML 共存？** `order/OrderService.java` 用 `LambdaQueryWrapper` 表达列表、状态筛选和游标查询；`backend/src/main/resources/mapper/order/OrderAtomicMapper.xml` 把抢单条件集中在同一条 `UPDATE`。`mapper/custody/CustodyAtomicMapper.xml` 显式控制核销及锁查询，`mapper/ops/OpsPatrolMapper.xml` 写巡检的反连接和限量。框架减少 CRUD 样板，XML 让并发不变量可审查。

**问：为什么 uni-app 双端，边界在哪？** `client-uniapp/package.json` 提供 `build:h5`、`build:mp-weixin`；同一套 Vue 页面和 API 层服务家属、陪诊员。H5 可在本机浏览器演示，不以前置公网发布或小程序备案为条件，并不意味着公网部署免手续。项目只协调非临床陪诊、资质准入和物件记录，不做诊疗、处方、代挂号或真实支付清算；演示不使用患者数据。设计理由见 [ADR-001](architecture-decisions.md)。

## 2. 并发与一致性

**问：十线程同时抢同一单怎样只赢一个？** `backend/src/test/java/com/silverescort/order/OrderWorkflowAndConcurrencyIntegrationTest.java` 用 10 个线程和闩锁制造竞争。`domain/entity/EscortOrderEntity.java` 声明 `@Version`；抢单并不靠注解隐式生成 SQL，而由 `OrderAtomicMapper.xml` 写 `WHERE id = #{orderId} AND status = 'PENDING' AND escort_user_id IS NULL AND version = #{expectedVersion}`，同条语句分配陪诊员、改状态并递增版本。`order/OrderService.java` 将失败映射为 `ORDER_ALREADY_TAKEN`（HTTP 409 / `40902`）。

**问：六位码为何不会被消费两次？** `custody/CustodyService.java` 先核验订单角色；`CustodyAtomicMapper.xml` 的确认语句同时约束物件 ID、订单 ID、当前状态、码、有效期与版本，成功原子清空码和到期时间并切状态。无效/过期/已消费对应 `CODE_INVALID_OR_EXPIRED`（`40906`）。完单检查不是 UI 提示：`order/OrderService.java` 对未归还物件返回 `UNRETURNED_CUSTODY_ITEMS`（`40904`）。

**问：业务提交后，幂等响应没记下来怎么办？** `ops/IdempotencyService.java` 用 `REQUIRES_NEW` 管理记录；处理中记录有 2 分钟短租约，已完成同请求回放响应，不同请求不可复用同一键。业务成功而完成记录落库失败时尝试标记 `UNCERTAIN`，24 小时内拒绝自动重跑，不承诺永久 exactly-once。完成更新带 `PROCESSING` 状态等条件并检查 `updated != 1`；否则抛 `IDEMPOTENCY_CONFLICT`，不把旧持有者的回写当成功。两分钟是处理租约，不是业务重试授权。

**问：为什么增项汇总不写成 `total_amount = base_amount + extra_amount + delta`？** MySQL 单表 `UPDATE` 的赋值通常按从左到右求值；如果前面已增加 `extra_amount`，后面的表达式再加 `delta` 就可能重复。不能把 H2 `MODE=MySQL` 的测试通过当成赋值语义一致的保证。实际 `backend/src/main/resources/mapper/charge/ExtraChargeAtomicMapper.xml` 使用 `SET extra_amount = extra_amount + #{deltaAmount}, total_amount = total_amount + #{deltaAmount}`，各读本列旧值。审批自身还由 `PENDING` 和版本限定，累计更新限 `ACCEPTED/ARRIVED/IN_SERVICE`，失败时事务回滚。冒烟直接断言总额等于基础费加 50 元。

## 3. 安全与存证

**问：锁什么、哈希什么、能证明什么？** `custody/CustodyChainService.java` 通过 `CustodyAtomicMapper.xml` 先锁 `escort_orders` 的订单行，再查锁该订单尾块（`FOR UPDATE`），以 `(order_id, seq_no)` 唯一约束兜底。`V1__init_schema.sql` 的 `recorded_at_ms BIGINT` 把用于摘要的时间固定为毫秒整数，不依赖数据库往返时的时间精度。规范串按字段写 `长度:内容|`，分隔符进入内容也不会产生同一拼接表示。验链交叉核对物件与区块，检测无链块物件、无物件区块及尾块/整链删除；它不是外部时间戳或公证，不能声称对掌握全部写权限的一方提供独立证明。

**问：JWT 无状态，拉黑为什么不必等它过期？** `auth/JwtAuthenticationFilter.java` 校验签名后重读用户与陪诊员状态，`auth/OrderAccessHelper.java` 再做角色、资质和订单归属授权。`common/ErrorCode.java` 区分未审核 `40302` 与拉黑 `40303`；即时停权指后续请求重新授权，不等同于销毁已发 JWT 或保证主动断开既有 SSE。

**问：为什么知道文件名也拿不到照片？** `ops/FileStorageService.java` 在上传路径校验图像魔数并计算摘要；下载按上传者/管理员以及实际关联订单的授权判断，不依赖文件名不可猜，也不新增文件授权表。现场验收以同一订单的家属验证上传未挂载 `403`、关联 `ARRIVED` 后 `200`；跨订单/跨用户场景另由 `backend/src/test/java/com/silverescort/ops/OpsFilePatrolAndAuditIntegrationTest.java` 覆盖。

**问：演示密码与外链应该怎样处理？** `admin-web/src/views/LoginView.vue` 以 `DEV` / `VITE_ENABLE_DEMO` 控制演示入口；生产构建不要打开覆盖开关，并检查产物。**不能声称双端均已剥离**：`client-uniapp/src/pages/login/index.vue` 仍带演示填充。管理台证据图走同源文件路径约束；`client-uniapp/src/api/http.ts` 允许配置受格式约束的 origin，默认 H5 同源，并不是强制同源。公开部署前应移除种子账号及移动端演示密码、关闭 mock，核验含凭据的图片/流 URL，避免查询串凭据进入日志。

## 4. 实时通信与任务治理

**问：初次 SSE 握手成功，为什么异步还会 403？** `auth/SecurityConfig.java` 单独放行 `DispatcherType.ASYNC` 重派发；原始 `GET /api/v1/orders/{orderId}/stream` 仍由 `order/OrderController.java` 授权。`order/OrderProgressSseService.java` 绑定 `SseEmitter`，按订单锁协调订阅发送及移除，避免失败订阅残留；事务通知通过 `TransactionSynchronization.afterCommit()` 发送，防止回滚的打卡被推到家属端。代理收到真实 `ORDER_SNAPSHOT` 只是握手/首帧验收，不等于重连、长连接或集群容量验证。

**问：微信端怎样追进度？** `client-uniapp/src/utils/progressSync.ts` 实现增量同步；`client-uniapp/src/pages/order/detail.vue` 在 H5 走 SSE、失败降级轮询，小程序直接轮询。`/api/v1/orders/{orderId}/milestones/incremental?afterId=` 用 ID 做前进游标，结果有 `latestMilestoneId` 和 `hasMore`，避免每次取全量时间轴。

**问：巡检只扫 500 条，后面会饿死吗？** `backend/src/main/resources/mapper/ops/OpsPatrolMapper.xml` 先以 `NOT EXISTS` 排除该订单同类已告警记录，再 `LIMIT 500`；否则旧告警占满窗口，后续候选永远扫不到。`ops/OrderPatrolScheduler.java` 定时触发，`ops/AdminOpsController.java` 提供手动入口；固定窗口和新增为 0 的重跑不表示可以无界吞吐。

## 5. 质量与多智能体工程

**问：哪些数据可用于答辩，哪些必须重验？** [阶段一 L2 记录](../multi-agent/records/TASK-20261227-01-审查意见.md) 记录早期基线变异验证 **4/4 击杀**、最终基线 H2 MySQL 模式 **38/38** 测试通过；两项不是同一次运行，也不能称 38 个纯单元测试。[阶段二联调记录](../multi-agent/records/TASK-20261227-02-审查意见.md) 记录真实 Docker MySQL 8 + Spring Boot + 两个 Vite 代理联通。Compose 标签为 `mysql:8.0`，归档未固定到 `8.0.46`；若要引用补丁版本，应在验收数据库记录 `SELECT VERSION()` 的实测值。

**问：L2 双审抓到了什么？** 同一轮独立阅读中，DeepSeek 发现链校验漏了 `RETURN_CODE_ISSUED` 与反向孤立物件；Codex Astra 发现 `LIMIT 500` 前未排除已告警对象及幂等状态栅栏缺失。复核还抓到“条件更新写了，却忽略返回 0 行”问题；`e0ee390` 收口为 `updated != 1` 冲突断言。经验：分别评审 SQL 候选集合、正反向状态不变量、失败分支的行数语义；不能以模型自评代替独立审查，也不要用历史签收替代新阶段验收。

## 6. 简历 STAR 模板

| 场景 | S / T | A | R（只引用已核实的证据） |
| --- | --- | --- | --- |
| Java 后端岗 | 抢单并发、请求重试可能形成重复履约 | 抢单条件更新、版本列、幂等终态和更新行数栅栏 | 10 线程用例验证唯一赢家；后端归档最终 38/38 通过 |
| 医疗信息化岗 | 家属不在场，医保卡流转与加项费用难追溯 | 设置交接/归还双确认、未归还完单守卫、增项审批、审计 | 集成用例验证 `40904` 和四块验链；明确非临床、非公证边界 |
| 本科毕设答辩 | 需要演示从下单到存证、异常处置的完整故事 | uni-app 双端、管理台、SSE/游标降级和 Vite 代理 | 阶段二归档证明 MySQL 8 三端联通；阶段三现场运行冒烟，用实际输出答辩 |
