# 权限边界与审批红线（permissions.md）

权威总册：`https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`

## 1. 四角色权限矩阵

| 角色 | 允许范围 | 明确禁止 |
|---|---|---|
| 主控（`orchestrator-gemini-4-neon`） | 拆单、调度、≤ 1–2 文件（≤ 30 行）单回合微改、保存审查意见至 `multi-agent/records/`、L2 跨厂商只读复核与裁决 | 跳过审查宣告大改动闭环；亲自陷入多轮改码试错；未经用户触发私自开启 Swarm |
| 执行（`executor-codex-gpt-6.2`） | 仅修改任务单分配范围文件、运行校验、输出 `prove-it` 4 行收据至 `TASK-*-执行.md` | 修改受保护路径（`docs/readonly-standards`）；自行宣布审查通过；写入无 URL 注释或 3 类垃圾测试 |
| 审查（`reviewer-deepseek-flash-1214`） | HTTP 物理零写盘只读检查（L1 `deepseek-flash` / L2 `-Model deepseek-v4-pro`），输出去偏 5 要素问题清单 | 修改或新建任何文件；写入 `records/`；直接返工改代码；自审自己写的代码 |
| 搜索（`search-grok-4.7`） | 免审批自主单主题外部只读检索、写 `records/TASK-*-检索.md`、跑完查 `git status` | 修改项目代码或受保护路径；顺手读本地仓库推高 200K 翻倍线；创建 `records/README.md`；编造出处 |

## 2. 内外分流审批规则与 5 类红线

- **免审批自主执行**：外部只读检索（Grok）与任务单授权范围内的本地改动（Codex），由门禁与只读复审兜底。
- **必须先预览确认的 5 类红线**：
  1. 项目外副作用：登录、付费、发邮件/消息、外部表格/文档/数据库写入、对外发布、`git push`/PR、Wiki 推送或云端部署。
  2. 敏感信息保护：任何 API Key、Token、账号邮箱、本机用户路径（`/Users/...`、`/home/...`、`[A-Z]:\Users\`）或真实用户隐私写入项目或外发。
  3. 需求基线保护：未经用户确认改写项目基线或将未核实检索结论写入正式交付物。
  4. 只读与证据保护：修改或删除受保护目录（`docs/readonly-standards`）、正式交付物或唯一审查证据。
  5. 用户临时显式要求先审批再执行的事项。
