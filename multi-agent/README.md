# 慢病居家随访与 FHIR R4 互操作平台 多智能体协同目录（multi-agent）

本目录保存工作区内的四角色多智能体配置文件（v2.0）与任务归档记录；权威规则主源位于外部文档中心 `https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Rules-Guide`，脚本说明位于 `https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Code-Notes`。

## 目录结构

- `config/agents.json`：四角色注册表、L1/L2 分级双审策略、Sol/Astra 路由阈值、`prove-it` 策略、`protected_dirs` 与 `large_file_allowlist`。
- `config/permissions.md`：角色权限矩阵、受保护路径与 5 类审批红线。
- `config/routing.md`：按需读取的四角色能力/成本路由短表、Sol/Astra 切换阈值与 L1/L2 分级双审规则。
- `config/workflow.md`：端到端任务闭环（`/grill-me` / `architect` / `prove-it` / L1-L2 双审 / 3 轮熔断 / 月度 `checkup`）。
- `records/`：任务执行、检索、审查输入与审查意见归档目录（**严禁在 `records/` 内创建 `README.md`**）。

## 常用命令

- 门禁自检：`python -B .agents/scripts/verify-gates.py --mode cli --workspace "."`
- 配置本机 DeepSeek DPAPI 凭据：`powershell -NoProfile -ExecutionPolicy Bypass -File ".agents/scripts/configure-deepseek.ps1"`
