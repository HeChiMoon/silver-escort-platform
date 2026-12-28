# 五分钟答辩与招聘演示

演示目标：让家属看得见履约、核对得了加价，出了纠纷有记录可查。只用本地合成数据和道具，不上传真实医保卡、病历或患者照片。

## 场前准备

- Windows PowerShell 5.1、JDK 21、Maven、Node.js/npm、Python 3 和运行中的 Docker Compose。首次启动需准备 MySQL 8 镜像和构建依赖。脚本只启动 MySQL；Redis 不是本演示的前置条件。
- 在仓库根目录执行以下命令。`-SkipBuild` 只在 JAR 已存在时跳过 Maven；更改后端后不要用它。脚本将服务绑定到本机，PID 和日志保存在 `backend/target/`；运行期间不要执行 Maven `clean`，以免丢失 PID 文件。

```powershell
.\scripts\start-demo.ps1
python -B scripts/smoke-e2e.py
```

- 预检冒烟通过后**保持服务运行**直接进入下方七幕演示；全部演示结束后再执行 `.\scripts\start-demo.ps1 -Stop` 停止应用进程（MySQL 容器默认保留）。

- 管理台 `http://127.0.0.1:5173`，移动 H5 `http://127.0.0.1:5174`，Swagger UI `http://127.0.0.1:18080/swagger-ui/index.html`。家属、陪诊员各用独立浏览器配置文件或普通窗口与隐私窗口，避免 H5 会话互相覆盖。
- 冒烟会持久化订单、图片、模拟微信账号及审计记录，仅对本地演示库执行；退出码 `0` 才表示全通过。它验证 HTTP 和 SSE，不替代 UI 点击、扫码与真机验收。模拟微信登录需要后端未配置真实 AppID/AppSecret 且 `WECHAT_MOCK_ENABLED=true`。

| 角色 | 账号 | 本地种子密码 | 初始状态 | 演示用途 |
| --- | --- | --- | --- | --- |
| 管理员 | `admin` | `Silver@2026` | 启用 | 看板、验链、纠纷仲裁、拉黑、巡检 |
| 家属 | `family_hangzhou` | `Silver@2026` | 启用、有老人档案 | 下单、看进度、双确认、评价 |
| 陪诊员 | `escort_zhang` | `Silver@2026` | `APPROVED` | 抢单、拍照、托管、增项 |
| 陪诊员 | `escort_pending` | `Silver@2026` | `PENDING` | 展示已登录但大厅拒绝（`40302`） |

## 七幕联动

| 时间 | 镜头与操作 | 讲解与预期 |
| --- | --- | --- |
| 0:00–0:35 | 家属打开「关怀大字」，选老人、浙一庆春、科室、套餐及未来时段下单，记住新订单 ID。 | 展示大字模式与锁定的基础价。 |
| 0:35–1:20 | 陪诊员在大厅找到新单，先看脱敏信息再抢单；在订单详情上传道具照、打卡到院、接到老人。切回家属详情看进度。 | 接单前不显示原始联系电话；`ARRIVED`、`ELDER_MET` 是实际履约节点。 |
| 1:20–2:10 | 陪诊员登记医保卡，家属扫码或输入 6 位交接码确认。陪诊员打卡服务结束后，先尝试完单。 | 物件仍为 `IN_CUSTODY`；后端返回 HTTP `409` / `40904`。必要时在浏览器 Network 面板展示业务码，不投屏授权请求头。 |
| 2:10–2:45 | 陪诊员提交 50 元加时说明，切到家属侧确认。 | 审批前不进合计，审批后显示基础价 + 50 元。 |
| 2:45–3:45 | 陪诊员发起归还，家属核销归还码，完单并评 5 星。管理台 `Ctrl+K` 选「物件存证验链」，输入该订单 ID，点击「一键验链」。 | 单物件、未补发交接码时展示 4 个区块与扫描动效；对照下方完整性反例。 |
| 3:45–4:30 | 保持陪诊员会话，管理员将该陪诊员拉黑，然后回原会话刷新大厅；到管理台点击「立即巡检」，查看告警中心。 | 原 JWT 的后续请求受限（`40303`），无需等过期；巡检也会定时执行，重复运行可能新增 0 条。拉黑留到最后，避免影响前五幕与冒烟。 |
| 4:30–5:00 | 展示已构建的 `client-uniapp/dist/build/mp-weixin`，在微信开发者工具导入该目录。 | 同一套代码还有小程序产物；区分本地 H5 演示、开发者工具预览和真机发布。 |

**数据库修改反例**：不要改答辩现场订单。用隔离测试库运行下列集成测试（可提前准备输出）：该测试先验证 4 块有效，再用 `UPDATE custody_chain_logs SET payload_summary = ? WHERE order_id = ? AND seq_no = 2` 修改测试数据，断言 `valid=false` 且 `brokenSeqNo=2`。对照现场的正常验链结果讲解；这是数据库内容被改动后的完整性检查，不是区块链或第三方公证。

```powershell
mvn -f backend/pom.xml '-Dtest=EndToEndEscortFlowIntegrationTest' test
```

**小程序构建与连接**：在 `client-uniapp` 目录执行 `npm ci`、`npm run build:mp-weixin`。开发者工具导入后，通过登录页「高级：设置 API 地址」或构建变量 `VITE_API_BASE_URL` 配置工具可访问的后端。本机演示配置只绑回环；手机上的 `127.0.0.1` 不是电脑。真机网络与微信请求域名、真实登录配置需另验，不把本地演示栈直接暴露到公网。

## 排障与复位

- **端口冲突**：启动脚本默认不用 `8080`，也不拉起占 `6379` 的 Redis。自定义三个服务端口后，同时传入冒烟脚本的 `--backend-url`、`--admin-url`、`--client-url`。MySQL 的 `3307` 被占时，统一改 `.env` 的 `MYSQL_PORT` 后重新启动。
- **MySQL 不健康**：运行 `docker compose ps mysql`、`docker compose logs mysql`。已有数据卷时改变初始化密码不会重置库内账号。后端或 Vite 未就绪时看 `backend/target/demo-*.log`，不要对外贴未经检查的日志或请求详情。
- **H5 登录/代理异常**：登录页把「API 服务地址」清空回到同源代理；检查 `.env` 没有设置远端 `VITE_API_BASE_URL`。若陪诊员已拉黑或种子数据被改，先复位后再跑冒烟。
- **重建本地合成数据（会删除 Compose 项目数据卷，包括 Redis 卷，如已创建）**：确认没有要保留的数据后执行以下命令。仅重建容器不删卷不会重置订单；重新启动后 Flyway 会重新装载种子。`backend/uploads` 中的本地文件不由此命令删除。

```powershell
.\scripts\start-demo.ps1 -Stop
docker compose down --volumes
.\scripts\start-demo.ps1 -SkipBuild
```
