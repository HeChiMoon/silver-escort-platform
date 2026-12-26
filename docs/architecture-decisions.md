# ADR-001：系统定位、技术选型与 MVP 范围决策记录

> 日期：2026-12-26  
> 来源：8 轮 `/grill-me` 压力测试收敛结论

## 1. 核心目标与受众定位

- **核心目标**：求职/实习高含金量技术作品集（瞄准**医疗信息化 / 数字健康研发**岗），并与医学信息工程本科毕设高度协同。
- **产品主线**：慢病居家随访与 HL7 FHIR R4 数据互操作平台，兼容**高血压 / 糖尿病 / 膝骨关节炎**三类慢病场景。
- **合规红线**：个人主体微信小程序严格定位于“个人健康记录与家庭随访管理工具”（非诊疗类目），严禁出现医学诊断、开药或疗效承诺表述。

## 2. 技术选型与载体分工（Boring Tech 优先）

| 模块 | 目录 | 技术栈 | 核心职责 |
|---|---|---|---|
| **独立后端** | `backend/` | Java 21 + Spring Boot 3 + MySQL 8 + Redis 7 + Flyway + SpringDoc OpenAPI 3 | 认证鉴权（JWT + 微信 `code2Session` + RBAC）、家庭绑定数据隔离、操作审计日志、**HL7 FHIR R4 映射与校验引擎**（`Patient`/`Observation`/`QuestionnaireResponse`/`CarePlan`/`Bundle`）、**可配置临床风险分层规则引擎**、定时随访任务调度、接口幂等、轻量 LLM SSE 流式摘要与降级 |
| **医护随访台** | `web-console/` | Vue 3 + TypeScript + Vite | 高危患者队列、异常预警处置闭环、随访计划编排、FHIR R4 Bundle 导入/导出与结构校验面板、AI 随访摘要 SSE 流式生成、审计日志 |
| **患者/家属端** | `miniprogram/` | 个人主体微信小程序（原生） | 适老化建档、血压/血糖/疼痛指标打卡、6.26 量表筛查、每日随访打卡、扫码绑定家属与预警同步、纯文字慢病科普问答 |
| **基础设施** | 根目录 | `docker-compose.yml`（MySQL 8.0 + Redis 7.4） | 本地零成本一键拉起开发与演示环境（默认 `127.0.0.1:3307` 规避本机 3306 冲突） |

## 3. 明确不做（坚决剔除的高阻力低收益项）

1. 彻底放弃摄像头拍照姿态识别（BodyPosture / 关键点角度启发式）。
2. 彻底放弃同步串行 ASR + LLM + TTS 语音长链路（规避超时雪崩）。
3. 放弃微信云开发零散云函数，统一由规范 Spring Boot 3 REST API 承接。
4. 现阶段不采购公网服务器、域名或云托管；待个人小程序备案通过后再择机选微信云托管或学生机。

## 4. 需维护的外部凭据与运维清单

- **开发期（¥0）**：仅可选配置 1 个环境变量 `DASHSCOPE_API_KEY`（未配置时 AI 摘要自动降级为确定性规则模板，不影响全部核心业务运行）。
- **真机上线期**：个人主体新备案小程序的 `WECHAT_APPID` / `WECHAT_APPSECRET`（免费备案）及后续托管服务。

## 5. 四阶段 MVP 里程碑与 Swarm 互斥切片规划

- **阶段 0（已完成）**：Monorepo 骨架、`docker-compose.yml`、多智能体 v2.0 与 `verify-gates.py` 门禁初始化。
- **阶段 1（后端硬实力）**：Flyway 数据模型 + JWT/RBAC/审计 + HL7 FHIR R4 映射/校验 + 临床风险规则引擎 + 随访工单状态机 + JUnit 5 单元测试（含 `prove-it` 变异测试）。
- **阶段 2（轻量 AI + Vue 3 医护台）**：SSE 流式随访摘要与降级 + Vue 3 医护队列、预警处置、FHIR 导入导出校验台。
- **阶段 3（个人小程序患者/家属端）**：按需移植适老化页面与扫码绑定，对接后端 REST API 跑通双端全链路联调与演示脚本。

**Swarm 并行所有权切片**：
- `Slice-Backend`：`backend/**`
- `Slice-Web`：`web-console/**`
- `Slice-MiniProgram`：`miniprogram/**`
- 主控独占共享契约：`docker-compose.yml`、`.env.example`、`docs/architecture-decisions.md`、`AGENTS.md`、`.gitignore`、`multi-agent/config/**`
