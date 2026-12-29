# 透明可信「银发陪诊」履约追踪与医疗物件存证平台（`silver-escort-platform`）

面向独居/高龄老人与异地子女的透明可信陪诊履约追踪与重要医疗物件防丢存证系统：一套 **Spring Boot 3 + MyBatis-Plus** 后端同时支撑 **Vue 3 平台管理台** 与 **uni-app（H5 + 微信小程序）家属/陪诊员双端**。

> **合规定位声明**：本系统定位于就诊流程透明化协助、陪诊员资质准入与重要物件交接存证，不提供医疗诊断、处方开具、药品推荐或代挂号黄牛服务。

## 系统架构（Monorepo）

```text
silver-escort-platform/
├── backend/                     # Java 21 + Spring Boot 3 + MyBatis-Plus + MySQL 8 + Flyway + JWT/RBAC + SSE + SHA-256 存证链
├── admin-web/                   # Vue 3 + TypeScript + Element Plus（陪诊员审核、超时告警、SHA-256 一键验链、纠纷仲裁）
├── client-uniapp/               # uni-app（Vue 3 + Vite）：一套代码编译 H5 手机端与微信小程序（家属盯进度 + 陪诊员抢单打卡）
├── docs/
│   ├── architecture-decisions.md # 架构决策记录（ADR-001 / ADR-002）
│   ├── demo-walkthrough.md       # 五分钟答辩与七幕演示脚本
│   ├── interview-qa.md           # 面试深挖 Q&A 与简历 STAR 模板
│   └── readonly-standards/       # 受保护只读标准原件目录
├── docker-compose.yml           # 本地 MySQL 8.0 + Redis 7.4 基础设施
├── AGENTS.md                    # Antigravity 多智能体单源工作约定入口
├── .agents/                     # 四角色子代理、封装脚本、Hooks 门禁
└── multi-agent/config/          # 四角色路由、L1/L2 分级双审与权限配置
```

## 核心技术与民生痛点闭环

1. **三角色数据隔离与陪诊员准入**：JWT + RBAC + 订单归属防越权（IDOR），接单前脱敏隐藏老人联系方式；陪诊员需审核通过才可抢单，拉黑立即停权。
2. **高并发抢单防超卖**：数据库 `@Version` 乐观锁 + 条件更新（`WHERE status='PENDING'`）+ 接口幂等防重复下单，确保一单仅由一名陪诊员抢中。
3. **强契约履约状态机 + 短票据双通道同步**：显式订单状态机杜绝乱跳步；彻底移除 URL `?token=`，改由 `POST /api/v1/auth/resource-tickets` 签发单资源短票据（`ORDER_STREAM` 30s 一次性消费、`FILE`/`EVIDENCE_PDF` 60s 单资源绑定）；Web 端通过 **SSE** 推送节点与行前留言（`ORDER_MESSAGE`），小程序端兼容 `?afterId=` 增量拉取。
4. **重要医疗物件双确认 + `SHA-256` 存证链 + 中文 PDF 报告**：针对医保卡、身份证、病历本、病理切片实施 `sep:custody:v1` 二维码/6 位核销码双确认（5 分钟错 5 次锁定 `42901`），未归还物件硬拦截完单（`40904`）；交接日志串联 `SHA-256` 哈希链，支持一键验链与 **Apache PDFBox 3.0.3** 纯 Java 中文存证报告导出。
5. **透明计价、纠纷举证与超时巡检**：基础费用下单锁定、超时增项家属二次确认留痕；支持纠纷举证照片上传与对象级授权仲裁对照；定时任务 `NOT EXISTS + LIMIT 500` 幂等巡检超时与未归还证件并触发告警。

## 本机环境基线

- JDK 21 LTS（`21.0.6`）+ Apache Maven `3.8.9`
- Docker（MySQL 8.0 映射本地 `127.0.0.1:3307`，Redis 7.4 映射 `127.0.0.1:6379`；离线单测使用 H2 MySQL 兼容模式 + Flyway）
- Node.js `v24.11.1` + Python `3.11.9`

## 五阶段交付

| 阶段 | 交付 |
|---|---|
| 1 · 后端核心 | 订单、资质、物件托管、增项、巡检和审计；Flyway 迁移、集成测试（38/38）、4/4 变异击杀与 L2 审查。 |
| 2 · 前端双端 | Vue 管理台与 uni-app 家属/陪诊员端，共用统一 API；H5、微信小程序构建与适老关怀大字模式。 |
| 3 · 演示与验收 | Windows 一键启停、真实 HTTP/SSE 验收脚本、七幕演示走查与面试深挖文档。 |
| 4A · 安全与产品深化（后端） | Flyway `V3`（13 张表）、Redis + JVM 内存降级 `EphemeralStore`、防暴破限流（`42900`/`42901`）、单资源短票据（移除 `?token=`）、PDFBox 3.0.3 中文存证报告、行前留言与纠纷举证 API（41/41 离线测试 + L2 双审）。 |
| 4B · 双端接入与全链路验收 | `admin-web` 与 `client-uniapp` 全面迁移短票据、PDF 导出、`sep:custody:v1` 二维码核销、留言协同与纠纷举证图；Vitest 12/12 + 29/29、H5/`mp-weixin` 构建与真实三端 43 路径 E2E 全绿。 |
| 阶段 5 | 全栈 Docker 化、统一 Nginx 网关、2C2G 云端加固、CI 与部署文档 |

阅读：[架构决策](docs/architecture-decisions.md) · [演示走查](docs/demo-walkthrough.md) · [面试深挖](docs/interview-qa.md)

## 本地一键演示

启动 Docker 后，在仓库根目录执行（兼容 Windows PowerShell 5.1）：

```powershell
.\scripts\start-demo.ps1
python -B scripts/smoke-e2e.py
```

演示结束后执行 `.\scripts\start-demo.ps1 -Stop` 停止脚本拉起的应用进程（保留数据库容器）。默认入口：`http://127.0.0.1:5173`（管理台）、`http://127.0.0.1:5174`（H5）、`http://127.0.0.1:18080/swagger-ui/index.html`（Swagger）。启动器仅拉起 MySQL（Redis 为可选依赖，未启用时自动降级 `InMemoryEphemeralStore`）。冒烟覆盖 43 个 OpenAPI 路径、旧 `?token=` 401 拒绝、短票据复用与防重放 `40103`、订单留言、PDFBox `%PDF-` 导出及四区块验链，全部通过才退出 `0`。

## 测试与构建

从仓库根目录执行。后端测试使用 H2 的 MySQL 模式；真实 MySQL 集成另跑上述冒烟。在停止演示后再运行 Maven `clean`。

```powershell
mvn -f backend/pom.xml clean test
mvn -f backend/pom.xml package -DskipTests

Push-Location admin-web
npm ci
npm run type-check
npm test
npm run build
Pop-Location

Push-Location client-uniapp
npm ci
npm run typecheck
npm test
npm run build:h5
npm run build:mp-weixin
Pop-Location
```

## 多智能体开发门禁

```powershell
python -B .agents/scripts/verify-gates.py --mode cli --workspace "." --check-paths "backend,admin-web,client-uniapp,scripts"
```

## 外部文档中心

- [Wiki 首页](https://github.com/HeChiMoon/silver-escort-platform/wiki/Home)
- [Rules-Guide](https://github.com/HeChiMoon/silver-escort-platform/wiki/Rules-Guide)
- [Code-Notes](https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes)

## Docker 生产部署

Stage 5 provides a full-stack production Compose deployment with a private MySQL/Redis/backend network and a unified Nginx gateway:

```sh
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --build
```

Start from `.env.prod.example`, choose strict-production or cloud-demo switches, and follow the [10-minute deployment guide](docs/deployment.md). The gateway serves the client at `/`, the admin console at `/admin/`, and keeps Swagger routes private.
