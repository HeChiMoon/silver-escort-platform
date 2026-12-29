<div align="center">

<img src="docs/assets/hero-banner.jpg" alt="Silver Escort Platform Banner" width="100%" />

# 银发陪诊 · 履约追踪与医疗物件存证平台

**面向独居/高龄老人与异地子女的透明可信陪诊履约系统 · 一套后端支撑管理台、H5 与微信小程序**

[![CI](https://github.com/HeChiMoon/silver-escort-platform/actions/workflows/ci.yml/badge.svg)](https://github.com/HeChiMoon/silver-escort-platform/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21_LTS-145C4E?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4.3-1E7A68?style=flat-square&logo=springboot&logoColor=white)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.7-2A9D8F?style=flat-square)
![Vue 3](https://img.shields.io/badge/Vue-3_+_Element_Plus-35495E?style=flat-square&logo=vuedotjs&logoColor=4FC08D)
![uni-app](https://img.shields.io/badge/uni--app-H5_%2B_微信小程序-2B9939?style=flat-square)
![MySQL 8](https://img.shields.io/badge/MySQL-8.0-4479A1?style=flat-square&logo=mysql&logoColor=white)
![Redis 7.4](https://img.shields.io/badge/Redis-7.4_Lua_%2B_内存降级-DC382D?style=flat-square&logo=redis&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2C2G_全栈编排-2496ED?style=flat-square&logo=docker&logoColor=white)

[界面实景预览](#-界面实景预览) · [系统架构](#-系统架构) · [核心亮点](#-核心工程亮点) · [五阶段基线](#-五阶段工程交付与实测基线) · [快速启动](#-本地一键演示) · [云端部署](#-全栈-docker-一键部署) · [Wiki 文档中心](https://github.com/HeChiMoon/silver-escort-platform/wiki/Home)

</div>

> [!NOTE]
> **合规定位声明**：本系统定位于就诊流程透明化协助、陪诊员资质准入与重要医疗物件交接存证，**不提供**医疗诊断、处方开具、药品推荐或代挂号黄牛服务；本地与在线演示均仅使用杭州合成样本数据，严禁上传真实患者隐私。

---

## 📸 界面实景预览

### 平台运营管理台（Vue 3 + TypeScript + Element Plus）

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/assets/admin-dashboard.png" alt="运营总览与杭州三甲看板" width="100%" />
      <br />
      <sub><b>运营总览看板</b> · 异常告警前置、杭州三甲订单分布与一键巡检</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/assets/admin-custody-verify.png" alt="SHA-256 物件存证四区块一键验链" width="100%" />
      <br />
      <sub><b>SHA-256 一键验链与 PDF 导出</b> · 互锁区块账本校验与纯 Java 中文存证报告</sub>
    </td>
  </tr>
</table>

### 家属 / 陪诊员移动双端（uni-app 一套代码编译 H5 & 微信小程序）

<table>
  <tr>
    <td width="33%" align="center">
      <img src="docs/assets/mobile-orders.png" alt="移动端订单列表与关怀大字入口" width="260" />
      <br />
      <sub><b>家属端订单列表</b> · 适老「关怀大字」切换、号码脱敏与状态筛选</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/mobile-order-detail.png" alt="订单透明计价与 PDF 存证导出" width="260" />
      <br />
      <sub><b>透明费用拆解与导出</b> · 基础费 + 审批增项明细、PDF 报告与快捷留言</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/mobile-order-timeline.png" alt="SSE 实时履约时间轴与 SHA-256 照片指纹" width="260" />
      <br />
      <sub><b>SSE 实时履约时间轴</b> · 行前清单、集合留言与照片 SHA-256 存证指纹</sub>
    </td>
  </tr>
</table>

---

## 🏗 系统架构

```mermaid
flowchart LR
    subgraph Clients["多端入口"]
        H5["移动 H5 / 适老关怀大字"]
        WX["微信小程序 (mp-weixin)"]
        ADMIN["Vue 3 运营管理台"]
    end

    subgraph Gateway["统一 Nginx 网关 (deploy/nginx)"]
        NGX["/ H5 · /admin/ 管理台<br/>/api/ 代理 · SSE 禁缓冲<br/>Swagger 404 屏蔽"]
    end

    subgraph Backend["Spring Boot 3.4.3 统一后端 (Java 21)"]
        AUTH["JWT + RBAC + 单资源短 Ticket<br/>(零 URL ?token=)"]
        CORE["订单状态机 · 乐观锁抢单<br/>物件双确认 · 透明增项 · 留言/仲裁"]
        CHAIN["SHA-256 防篡改存证链<br/>Apache PDFBox 3.0.3 中文报告"]
        OPS["定时巡检 (NOT EXISTS + LIMIT 500)<br/>幂等租约 · 审计日志 · 防暴破限流"]
    end

    subgraph Infra["数据与缓存底座 (私有内网)"]
        MYSQL[("MySQL 8.0<br/>Flyway V1–V3 · 13 张表")]
        REDIS[("Redis 7.4<br/>Lua 原子限流 / 短票据<br/>(支持 JVM 内存降级)")]
    end

    H5 --> NGX
    WX --> NGX
    ADMIN --> NGX
    NGX --> AUTH
    AUTH --> CORE
    CORE --> CHAIN
    CORE --> OPS
    Backend --> MYSQL
    Backend --> REDIS
```

### 仓库结构（Monorepo）

```text
silver-escort-platform/
├── backend/                     # Java 21 + Spring Boot 3.4.3 + MyBatis-Plus + Flyway V1–V3 + PDFBox 3.0.3 + Dockerfile
├── admin-web/                   # Vue 3 + TypeScript + Element Plus（/admin/ 网关基路径兼容）
├── client-uniapp/               # uni-app（Vue 3 + Vite）：一套代码编译 H5 与 mp-weixin 微信小程序
├── deploy/nginx/                # 统一网关多阶段 Dockerfile、SSE 无缓冲反代配置与 HTTPS/TLS 模板
├── docs/
│   ├── architecture-decisions.md # 架构决策记录（ADR-001 / ADR-002 / ADR-003）
│   ├── demo-walkthrough.md       # 五分钟答辩与七幕演示走查
│   ├── interview-qa.md           # 面试深挖 Q&A 与简历 STAR 模板
│   ├── deployment.md             # 2C2G 云服务器 10 分钟 Docker 部署指南
│   └── assets/                   # README 顶栏视觉与实景界面截图
├── docker-compose.yml           # 本机开发底座（MySQL 8.0 + Redis 7.4）
├── docker-compose.prod.yml      # 2C2G 生产全栈编排（四容器隔离内网，实测总内存 ~481–491 MiB）
├── .env.prod.example            # 生产/云端演示双模环境变量模板（强密钥 fail-fast）
├── .github/workflows/ci.yml     # GitHub Actions 三路并行 CI（后端单测 + 双端构建 + 门禁校验）
├── scripts/                     # start-demo.ps1（含 -BindLan）与 smoke-e2e.py（含 --gateway-url）
└── AGENTS.md                    # Antigravity 多智能体单源工作约定入口
```

---

## ✨ 核心工程亮点

| 维度 | 关键实现与工程护城河 |
| --- | --- |
| **三角色隔离与防越权** | JWT + RBAC + 订单归属 IDOR 校验；接单前脱敏隐藏老人联系方式；陪诊员审核准入，拉黑后后续请求即时返 `40303` 无需等待 JWT 过期。 |
| **高并发抢单与防重放** | 数据库 `@Version` 乐观锁 + 条件 `UPDATE`（10 线程并发唯一赢家）；接口幂等持 2 分钟 `PROCESSING` 短租约 + `UNCERTAIN` 终态 + `updated != 1` 栅栏。 |
| **零 URL `?token=` 短票据** | 彻底移除 URL 长效 JWT；经 `POST /api/v1/auth/resource-tickets` 签发绑定单资源的 32 字节短票据（`ORDER_STREAM` 30s 一次性消费重放返 `40103`，`FILE`/`EVIDENCE_PDF` 60s 绑定防串单）。 |
| **防暴破限流与双模降级** | `RateLimitService` + `EphemeralStore`（Redis Lua 原子计数，离线/未启 Redis 自动降级 JVM 内存）；6 位核销码 5 分钟错 5 次锁定 10 分钟（`42901`），登录/下单限流（`42900`）。 |
| **物件双确认 + `SHA-256` 链 + PDF** | 医保卡/身份证/病历本/病理切片采用 `sep:custody:v1` 二维码与 6 位码双确认，未归还硬拦截完单（`40904`）；长度前缀 `SHA-256` 哈希链支持断点定位，**Apache PDFBox 3.0.3** 纯 Java 导出带验链印章中文报告。 |
| **实时双通道与 2C2G 容器化** | Web 端经 Nginx 无缓冲 SSE 实时推送打卡与行前留言（`ORDER_MESSAGE`），小程序端以 `?afterId=` 游标补拉；四容器生产编排实测仅占 ~491 MiB 内存，适配 2C2G 云服务器流畅运行。 |

---

## 📊 五阶段工程交付与实测基线

| 阶段 | 核心交付 | 已核实工程实证 |
| --- | --- | --- |
| **1 · 后端核心** | 6 大业务模块、Flyway 迁移、乐观锁抢单、SHA-256 存证链、定时巡检与审计幂等 | H2 MySQL 模式 `38/38` 测试、`4/4` 变异击杀、L2 双审闭环 |
| **2 · 双端前端** | Vue 3 管理台与 uni-app 家属/陪诊员端（适老关怀大字），H5 与微信小程序双端构建 | 真实 MySQL 8 三端联通与 DeepSeek 复审闭环 |
| **3 · 演示与问答** | Windows 一键启停、HTTP/SSE 全链路冒烟脚本、七幕演示走查与面试深挖 Q&A | 真实三端 `start-demo -> smoke-e2e -> -Stop` 全绿 |
| **4A · 安全与产品深化** | Flyway `V3`（13 张表）、Redis/内存降级限流、单资源短票据、PDFBox 中文报告、留言与纠纷举证 API | 后端 **`41/41`** 离线测试 + 真机 MySQL/Redis 冒烟 + L2 跨厂商双审 PASS |
| **4B · 双端接入验收** | 双端短票据迁移、二维码核销、PDF 导出、留言协同、纠纷举证图与局域网 `-BindLan` 调试 | 管理台 **`12/12`** + 移动端 **`30/30`** + H5/`mp-weixin` 构建 + 43 路径 E2E 全绿 |
| **5 · 全栈容器化与 CI** | 多阶段 Dockerfile（含 `fonts-wqy-zenhei`）、统一 Nginx 网关、2C2G 编排、云端部署手册与 GitHub Actions CI | 四容器实测内存 **~481–491 MiB**、本机与云端公网 80 端口网关冒烟全绿、L2 复审 0 P0/0 P1 |

---

## 🚀 本地一键演示

启动 Docker 后，在仓库根目录执行（兼容 Windows PowerShell 5.1）：

```powershell
.\scripts\start-demo.ps1
python -B scripts/smoke-e2e.py
```

- 演示入口：`http://127.0.0.1:5173`（管理台）、`http://127.0.0.1:5174`（H5）、`http://127.0.0.1:18080/swagger-ui/index.html`（Swagger）。
- 手机同局域网微信小程序联调可附加 `-BindLan`（默认仍锁 `127.0.0.1`）；结束后执行 `.\scripts\start-demo.ps1 -Stop` 停止应用进程（保留 MySQL 容器）。
- 冒烟覆盖 43 个 OpenAPI 路径、旧 `?token=` 401 拒绝、短票据复用与防重放 `40103`、订单留言、PDFBox `%PDF-` 导出及四区块验链，全过返回退出码 `0`。

---

## 🐳 全栈 Docker 一键部署

生产与云端演示通过 [docker-compose.prod.yml](docker-compose.prod.yml) 统一编排（MySQL / Redis / Backend 全锁私有内网，仅暴露统一 Nginx 网关）：

```bash
cp .env.prod.example .env.prod
# 替换 .env.prod 中所有 replace-with- 强密钥；云端公网访问可将 GATEWAY_PORT 改为 80
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --build
python -B scripts/smoke-e2e.py --gateway-url http://127.0.0.1:18088
```

- 统一入口：`/`（移动 H5）、`/admin/`（运营管理台）、`/api/`（后端 API，含 SSE 禁缓冲）；`/swagger-ui` 与 `/v3/api-docs` 默认返回 `404`。
- 完整 2C2G 低内存部署、SSH 镜像流式推送与 HTTPS/微信小程序域名清单见 [docs/deployment.md](docs/deployment.md)。

<details>
<summary><b>📦 展开查看：本机环境基线、各模块测试构建与质量门禁命令</b></summary>

### 本机环境基线
- JDK 21 LTS（`21.0.6`）+ Apache Maven `3.8.9`
- Docker（MySQL 8.0 映射 `127.0.0.1:3307`，Redis 7.4 映射 `127.0.0.1:6379`；离线单测使用 H2 MySQL 模式 + Flyway）
- Node.js `v24.11.1` + Python `3.11.9`

### 全量测试与构建
```powershell
mvn -f backend/pom.xml clean test
mvn -f backend/pom.xml package -DskipTests

Push-Location admin-web
npm ci; npm run type-check; npm test; npm run build
Pop-Location

Push-Location client-uniapp
npm ci; npm run typecheck; npm test; npm run build:h5; npm run build:mp-weixin
Pop-Location
```

### 多智能体质量门禁
```powershell
python -B .agents/scripts/verify-gates.py --mode cli --workspace "." --check-paths "backend,admin-web,client-uniapp,scripts"
```

</details>

---

## 📚 文档与外部 Wiki 中心

| 仓库文档 | 外部 GitHub Wiki（权威单源） |
| --- | --- |
| [架构决策（ADR-001 / 002 / 003）](docs/architecture-decisions.md) | [Wiki 首页（Home）](https://github.com/HeChiMoon/silver-escort-platform/wiki/Home) |
| [五分钟答辩与七幕演示走查](docs/demo-walkthrough.md) | [协作规范与门禁总册（Rules-Guide）](https://github.com/HeChiMoon/silver-escort-platform/wiki/Rules-Guide) |
| [面试深挖 Q&A 与 STAR 模板](docs/interview-qa.md) | [脚本锚点与代码设计说明（Code-Notes）](https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes) |
| [云端 2C2G Docker 部署手册](docs/deployment.md) | — |
