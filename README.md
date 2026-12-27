# 透明可信「银发陪诊」履约追踪与医疗物件存证平台（`silver-escort-platform`）

面向独居/高龄老人与异地子女的透明可信陪诊履约追踪与重要医疗物件防丢存证系统：一套 **Spring Boot 3 + MyBatis** 后端同时支撑 **Vue 3 平台管理台** 与 **uni-app（H5 + 微信小程序）家属/陪诊员双端**。

> **合规定位声明**：本系统定位于就诊流程透明化协助、陪诊员资质准入与重要物件交接存证，不提供医疗诊断、处方开具、药品推荐或代挂号黄牛服务。

## 系统架构（Monorepo）

```text
silver-escort-platform/
├── backend/                     # Java 21 + Spring Boot 3 + MyBatis-Plus + MySQL 8 + Flyway + JWT/RBAC + SSE + SHA-256 存证链
├── admin-web/                   # Vue 3 + TypeScript + Element Plus（陪诊员审核、超时告警、SHA-256 一键验链、纠纷仲裁）
├── client-uniapp/               # uni-app（Vue 3 + Vite）：一套代码编译 H5 手机端与微信小程序（家属盯进度 + 陪诊员抢单打卡）
├── docs/
│   ├── architecture-decisions.md # 架构决策记录（ADR-001）
│   └── readonly-standards/      # 受保护只读标准原件目录
├── docker-compose.yml           # 本地 MySQL 8.0 + Redis 7.4 基础设施
├── AGENTS.md                    # Antigravity 多智能体单源工作约定入口
├── .agents/                     # 四角色子代理、封装脚本、Hooks 门禁
└── multi-agent/config/          # 四角色路由、L1/L2 分级双审与权限配置
```

## 核心技术与民生痛点闭环

1. **三角色数据隔离与陪诊员准入**：JWT + RBAC + 订单归属防越权（IDOR），接单前脱敏隐藏老人联系方式；陪诊员需审核通过才可抢单，拉黑立即停权。
2. **高并发抢单防超卖**：数据库 `@Version` 乐观锁 + 条件更新（`WHERE status='PENDING'`）+ 接口幂等防重复下单，确保一单仅由一名陪诊员抢中。
3. **强契约履约状态机 + 双通道进度同步**：显式订单状态机杜绝乱跳步；Web 端通过 **SSE** 实时看打卡进度与照片，小程序端兼容增量拉取接口。
4. **重要医疗物件双确认 + `SHA-256` 防篡改交接存证链**：针对医保卡、身份证、病历本、病理切片实施一次性交接码双确认，未归还物件时系统硬拦截完单；每条交接日志以 `SHA-256` 串联前序哈希，支持一键验链防篡改。
5. **透明计价与超时巡检**：基础费用下单锁定、超时增项必须家属二次确认留痕；定时任务幂等巡检迟到、节点停滞与未归还证件并自动触发告警。

## 本机环境基线

- JDK 21 LTS（`21.0.6`）+ Apache Maven `3.8.9`
- Docker（MySQL 8.0 映射本地 `127.0.0.1:3307`，Redis 7.4 映射 `127.0.0.1:6379`；离线单测使用 H2 MySQL 兼容模式 + Flyway）
- Node.js `v24.11.1` + Python `3.11.9`

## 快速启动本地基础设施

```powershell
Copy-Item .env.example .env
docker compose up -d
```

## 多智能体开发门禁

```powershell
python -B .agents/scripts/verify-gates.py --mode cli --workspace "."
```
