# 任务路由、模型能力短表与分级双审规则（routing.md）

> 按需读取（不常驻膨胀上下文）；权威总册：`https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`

## 1. 四角色能力与边界短表

| 角色 | 官方模型 | 上下文 / 成本边界 | 擅长 | 不适合 | 只读级 |
|---|---|---|---|---|---|
| 主控 | `Gemini 4 Neon` | Antigravity **512K**；思考输出 **`$15/1M`** | 规划拆单、≤ 1–2 文件微改、L2 跨厂商复核 | 多轮读写改码排错循环 | 编排权限 |
| 执行日常 | `gpt-6.2-sol`（CLI `≥ 0.166.0`） | 默认 `-ReasoningEffort medium` | ≤ 3 文件明确改动、返工、文档/单测 | 跨服务疑难排障/根因未明 | `-s read-only` 系统级 |
| 执行高难 | `gpt-6.2-astra`（`-HighDifficulty`） | 帮助中心已现 `GPT-6.3 Astra`（`≥ 0.177.1`） | 跨服务、鉴权/并发/迁移、重构、Sol 连败 2 轮 | 简单微改与文案 | `-s read-only` 系统级 |
| 审查 L1/L2 | `deepseek-flash` / `deepseek-v4-pro` | **1M**、低谷 `$0.15/$0.60` / 1M | L1 全量机械初审；L2 高危深度复核 | Flash 单独终审高危安全/并发 | **Tier 0 物理零写盘** |
| 搜索 | `grok-4.7` | **500K**，**≥ 200K 整单翻倍** | 单主题官方文档/标准/实时检索 | 多主题合包、顺手读本地仓 | Tier 2 plan + `git status` |

## 2. 三级调度路由

1. **主控单路直做**：仅限 **≤ 1–2 文件、≤ 30 行、单回合确定完成** 的微改或快速问答。
2. **子代理 / 单次脚本**：外部核查 → `search-grok`（单主题、3–5 次检索、禁读本地仓）；多文件编码 → `executor-codex`；独立只读审查 → `reviewer-deepseek`。
3. **Antigravity 原生 Swarm**：仅在用户显式调用 `/swarm` 或已处于 Swarm 会话时启用，用于 2+ 互斥切片并行攻坚或 Author ↔ Verifier 协作。

## 3. `gpt-6.2-sol` vs `gpt-6.2-astra` 切换阈值

- **留 `gpt-6.2-sol`**：≤ 3 个耦合清晰文件的明确实现、按审查意见返工、文档/配置/单测、根因已定位。
- **切 `gpt-6.2-astra`（`-HighDifficulty`）**：命中任一条即升级——① 跨服务/跨端联调排障；② 根因未明需建因果链；③ 鉴权/数据隔离/并发锁/数据迁移；④ 多模块全局不变量重构；⑤ Sol 连续 2 轮未通过。

## 4. L1 / L2 分级双审与去偏裁决

- **L1 默认单审**：常规文档、文案、配置、单模块小改 → `deepseek-flash`。
- **L2 自动升级双审（命中任一条即触发）**：鉴权/数据隔离/密钥与外部流式下载限额、并发异步状态机、跨 ≥ 2 服务接口协议、diff ≥ 300 行逻辑代码、`gpt-6.2-astra` 产出、返工第 2 轮仍不收敛。
- **L2 配对与裁决（严禁自审）**：Codex 产出 → `deepseek-v4-pro` 或 `Gemini 4 Neon` 只读复核；Neon 直改 → `codex exec -m gpt-6.2-astra -s read-only` + `deepseek-flash`。审查输入**只写现象与收据，严禁写猜测**；双审结果“**两家都提必改，单家先核实证据**”。
