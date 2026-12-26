---
description: 当前工作区的纯 Antigravity 四角色多智能体、外部文档优先、L1/L2 分级双审与 URL-only 注释规范
alwaysApply: true
---

# 多 agent 与自动化架构（Antigravity 原生）

固定工作区为当前仓库根目录；详细配置见 `multi-agent/config/`，权威规则主源为 `https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`（代码说明见 `https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Code-Notes`）。

- 主控：Antigravity 原生 `Gemini 4 Neon`（`gemini-4-neon`，512K 上限、思考输出 `$15/1M`），总控拆单、≤ 1–2 文件微改、保存审查意见至 `multi-agent/records/`，无需配置本机 `GEMINI_API_KEY`。
- 执行：OpenAI GPT-6.2（默认 `gpt-6.2-sol`，高难度 `-HighDifficulty` 切 `gpt-6.2-astra`，经 Codex CLI `≥ 0.166.0` 与 `.agents/scripts/codex-exec.ps1`），仅改分配范围，附 `prove-it` 4 行收据，不得自行宣称审查通过。
- 审查：默认 L1 `DeepSeek-V4.1-Flash-1214`（`deepseek-flash`，HTTP 物理零写盘只读，禁改文件与写 `records/`）；命中鉴权/数据隔离/密钥/并发状态机/跨服务/≥ 300 行/Astra 产出或第 2 轮不收敛升级 L2 双审（`-Model deepseek-v4-pro` 或跨厂商只读复核，严禁自审；输入只写现象不写猜测）。
- 搜索：`Grok 4.7`（`grok-4.7`，500K 窗口、≥ 200K 整单翻倍），严格单主题切片、禁读本地仓；Windows 保持 `--permission-mode plan --no-memory --no-subagents` 并跑完查 `git status`；命中 `multi-agent/config/permissions.md` 5 类红线暂停请示。

## 治理与安全铁律

- 新增或修改规则时优先更新外部文档/GitHub Wiki；业务技能放 `.agents/skills/*/SKILL.md`（≤ 500 行）；工作区不另建重复 `GEMINI.md`。
- 代码文件禁止保留不含有效外部 URL（`https://` 或 `file:///`）的注释或 docstring（仅豁免首行 shebang / UTF-8 编码声明）。
- 严禁修改受保护只读路径（`docs/readonly-standards`）；项目外副作用（`git push`/PR、Wiki 推送、云端部署、发邮件/消息、外部写入、登录付费）一律先预览确认；`/schedule` 仅出草稿；同一任务最多连续返工 3 轮。
- 严禁将 API Key、Token、账号邮箱、本机用户路径或真实用户隐私写入项目文件或外发。
