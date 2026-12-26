# 慢病居家随访与 HL7 FHIR R4 数据互操作平台（`chronic-care-fhir-platform`）

面向高血压、糖尿病与膝骨关节炎等慢病人群的双端居家随访与数据互操作管理系统（个人健康记录与家庭随访工具 + 医护 Web 随访工作台 + Spring Boot 3 规范后端）。

> **合规定位声明**：本系统定位为慢病居家健康记录、随访计划管理与 FHIR R4 互操作工程平台，不提供临床医学诊断、处方开具或替代医生诊疗服务。

## 系统架构（Monorepo）

```text
chronic-care-fhir-platform/
├── backend/                     # Java 21 + Spring Boot 3 + MySQL 8 + Redis + Flyway + FHIR R4 映射与风险规则引擎
├── web-console/                 # Vue 3 + TypeScript 医护随访工作台（队列/预警处置/FHIR导入导出/SSE AI摘要）
├── miniprogram/                 # 个人主体微信小程序（患者/家属端：指标打卡、量表、随访、扫码绑定、纯文字问答）
├── docs/
│   ├── architecture-decisions.md # 架构决策记录（ADR-001）
│   └── readonly-standards/      # 受保护只读标准原件目录
├── docker-compose.yml           # 本地 MySQL 8.0 + Redis 7.4 基础设施
├── AGENTS.md                    # Antigravity 多智能体单源工作约定入口
├── .agents/                     # 四角色子代理、封装脚本、Hooks 门禁
└── multi-agent/config/          # 四角色路由、L1/L2 分级双审与权限配置
```

## 本机环境基线（已验证）

- JDK 21 LTS（`21.0.6`）+ Apache Maven `3.8.9`
- Docker `29.4.1`（MySQL 8.0 映射本地 `127.0.0.1:3307` 避免与宿主机 3306 冲突，Redis 7.4 映射 `127.0.0.1:6379`）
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
