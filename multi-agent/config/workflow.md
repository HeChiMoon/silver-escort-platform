# 端到端协作工作流（workflow.md）

权威总册：`https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`

## 1. 标准任务闭环

1. **边界对齐与选型**：明确文件范围、受保护路径（`docs/readonly-standards`）与验收命令；需求模糊用 `/grill-me`（5 档追问 + `❓ Q｜标题` + `➡️ 建议`，够用即停）；新项目或接新云服务按需做 `architect` 选型（2–3 套 Boring Tech 对比 + 密钥/权限/运维面清单入外部文档/Wiki）。
2. **前置检索（按需）**：派 `search-grok` 单主题免审批检索（禁读本地仓、跑完查 `git status`），沉淀至 `multi-agent/records/TASK-YYYYMMDD-序号-检索.md`。
3. **受控实现与 UI 收尾**：≤ 1–2 文件微改主控直做；多文件交 `executor-codex`（按 Sol/Astra 阈值选档）或 Swarm 互斥切片，严守 URL-only 注释；改前端页面时按需执行 `de-slop` 减法（显式让位于项目 `DESIGN.md`/无障碍规范）。
4. **`prove-it` 实证自检**：运行项目测试与 `python -B .agents/scripts/verify-gates.py --mode cli --workspace "."`；交差必附 **4 行收据**（做了什么 / 测试与门禁输出 / 运行或界面核验 / 未验证项及原因），剔除 3 类垃圾测试（假装测试 / 自己考自己 / 死抠细节）。
5. **L1 / L2 分级只读复审**：整理 **6–15 KB 去偏审查输入（只写现象、diff 与硬收据，不写猜测）**；默认 L1 跑 `deepseek-review.ps1`，命中高危条件升级 L2 双审（`-Model deepseek-v4-pro` 或跨厂商只读，严禁自审；两家都提必改，单家先核实）；主控落盘 `TASK-YYYYMMDD-序号-审查意见.md`。
6. **裁决、防复发与 3 轮熔断**：无阻塞则预览确认项目外副作用后收口；同类错误第 2 次出现必须走 **4 层防复发升级梯**（结构杜绝 → 门禁/单测 + **变异验证必报错** → 视觉核验 → 规则表）；同一任务最多连续返工 **3 轮**，第 3 轮仍阻塞即停交用户裁决。

## 2. 进阶斜杠命令与月度治理

- `/grill-me`、`/plan`：需求澄清与方案拆解。
- `/swarm`：文件边界互斥并行攻坚与 Author ↔ Verifier 协作。
- `/goal`：长任务闭环，绑定确定验收命令、分级复审与 3 轮熔断。
- `/schedule`：仅用于月度 `checkup`（近 30 天扩展命中与上下文预算只读体检，确认后可逆移入 `.checkup-trash/<date>/`）与 `tidy`（`AGENTS.md ≤ 100 行`、收拢业务规则、清理死代码与核查 > 20 KB 源码 `warnings`）只读草稿。
- `/learn`：沉淀经验并优先回流外部文档 `https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`。
