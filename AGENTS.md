# 本项目工作约定（AGENTS.md）

> 本文件是 Antigravity 唯一工作区入口（不另建重复的 `GEMINI.md`）。完整规则与代码技术说明统一维护于外部文档中心 `https://github.com/HeChiMoon/silver-escort-platform/wiki/Rules-Guide`，工作区仅保留有效外部链接与核心索引。

## 项目概览

- 项目名称：透明可信「银发陪诊」履约追踪与医疗物件存证平台（`silver-escort-platform`）
- 固定工作区：当前仓库根目录（`.`）
- 多智能体配置：`multi-agent/`（路由表按需读 `multi-agent/config/routing.md`）
- 外部文档中心：`https://github.com/HeChiMoon/silver-escort-platform/wiki/Home`

## 五条铁律

1. **外部文档优先（单源防漂移）**：新增或修改长期开发规则、agent 约定或脚本说明时，优先更新外部文档 `https://github.com/HeChiMoon/silver-escort-platform/wiki/Rules-Guide` 与 `https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes`，代码内只保留有效外部 URL。
2. **代码注释 URL-only 硬约束**：代码文件禁止保留不含有效外部 URL（`https://` 或 `file:///`）的普通注释与冗余 docstring（仅豁免首行 shebang / UTF-8 编码声明）；“为什么这么做”写入 `https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes`。
3. **内外审批分流与只读保护**：严禁修改受保护路径（`docs/readonly-standards`）；任何项目外副作用（发邮件/消息、外部写入、`git push`/PR、Wiki 推送、云端部署、登录付费）必须先预览确认；外部只读检索与授权范围内本地改动免审批自主推进。
4. **安全与本机路径零泄漏**：严禁将 API Key、Token、账号邮箱、本机用户路径（`/Users/...`、`/home/...`、`[A-Z]:\Users\`）或真实用户隐私写入仓库或外发。
5. **实证交差、分级复审与 3 轮熔断**：主控仅直做 ≤ 1–2 文件（≤ 30 行）单回合微改；多文件改动交执行代理并附 `prove-it` 4 行收据（同类错第 2 次走 4 层防复发升级梯 + 变异验证）；默认 L1 `deepseek-flash` 初审，高危/跨服务/≥ 300 行/Astra 产出或第 2 轮不收敛升格 L2 双审（严禁自审），主控归档至 `multi-agent/records/`（禁建 `records/README.md`）；同一任务最多连续返工 3 轮；`/schedule` 仅出只读草稿。

## Agent 调度与门禁入口

- 主控：Antigravity 原生 `Gemini 4 Neon`（512K 上限，无须本机 `GEMINI_API_KEY`）
- 执行：`.agents/agents/executor-codex.md` → `.agents/scripts/codex-exec.ps1`（OpenAI GPT-6.2：`gpt-6.2-sol` / `-HighDifficulty` `gpt-6.2-astra`，Codex CLI `≥ 0.166.0`）
- 审查：`.agents/agents/reviewer-deepseek.md` → `.agents/scripts/deepseek-review.ps1`（L1 `deepseek-flash` / L2 `-Model deepseek-v4-pro` 或跨厂商只读，HTTP 物理零写盘）
- 搜索：`.agents/agents/search-grok.md` → `.agents/scripts/grok-search.ps1`（Grok 4.7，单主题切片、禁读本地仓、跑完查 `git status`）
- 门禁校验：`python -B .agents/scripts/verify-gates.py --mode cli --workspace "."`
