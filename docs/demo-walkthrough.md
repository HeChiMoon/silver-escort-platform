# 五分钟答辩与招聘演示

演示目标：让家属看得见履约、核对得了加价，出了纠纷有记录可查。只用本地合成数据和道具，不上传真实医保卡、病历或患者照片。

## 场前准备

- Windows PowerShell 5.1、JDK 21、Maven、Node.js/npm、Python 3 和 Docker Compose。Redis 是可选依赖：未启用或端口 `6379` 被占用时，`EphemeralStore` 自动降级为 `InMemoryEphemeralStore`，不阻塞离线演示。
- 在仓库根目录执行：

```powershell
.\scripts\start-demo.ps1
python -B scripts/smoke-e2e.py
```

- `scripts/smoke-e2e.py` 现验证 43 个 OpenAPI 路径、文件/SSE/PDF 的 legacy `?token=` HTTP `401` 拒绝、`FILE` 60 秒 Ticket 重用及错文件 `40103`、`ORDER_STREAM` 30 秒一次性 Ticket 与重放 `40103`、`CHECKLIST`/`MEETUP` 订单消息、`EVIDENCE_PDF` 的 `%PDF-` 导出，以及物件交接/归还、`40904`、增项审批和四区块 `SHA-256` 验链。退出码 `0` 才表示通过。
- 预检通过后**保持服务运行**直接进入七幕；全部演示结束后执行 `.\scripts\start-demo.ps1 -Stop` 停止应用进程（MySQL 容器默认保留）。管理台 `http://127.0.0.1:5173`，H5 `http://127.0.0.1:5174`，Swagger `http://127.0.0.1:18080/swagger-ui/index.html`。家属、陪诊员使用独立浏览器配置，避免会话互相覆盖。
- 模拟微信登录要求未配置真实 AppID/AppSecret 且 `WECHAT_MOCK_ENABLED=true`。本地种子密码只用于现场演示，公开发布前必须移除。

| 角色 | 账号 | 本地种子密码 | 初始状态 | 演示用途 |
| --- | --- | --- | --- | --- |
| 管理员 | `admin` | `Silver@2026` | 启用 | 看板、验链、纠纷仲裁、拉黑、巡检 |
| 家属 | `family_hangzhou` | `Silver@2026` | 启用、有老人档案 | 下单、看进度、双确认、评价 |
| 陪诊员 | `escort_zhang` | `Silver@2026` | `APPROVED` | 抢单、拍照、托管、增项 |
| 陪诊员 | `escort_pending` | `Silver@2026` | `PENDING` | 展示已登录但大厅拒绝（`40302`） |

## 七幕联动

| 时间 | 镜头与操作 | 讲解与预期 |
| --- | --- | --- |
| 0:00–0:35 | 家属打开「关怀大字」，选老人、浙一庆春、科室、套餐及未来时段下单，记住订单 ID。 | 展示大字模式与锁定的基础价。 |
| 0:35–1:25 | 陪诊员先看脱敏信息再抢单，上传道具照、打卡到院/接到老人，并用快捷回复发送 `CHECKLIST`、`MEETUP` 留言；切回家属详情查看实时进度与消息。 | 接单前不显示原始电话；事务提交后经 30s 一次性短 Ticket SSE 推送 `ORDER_MESSAGE`，移动端也可用 `/messages?afterId=` 补拉。 |
| 1:25–2:15 | 陪诊员登记医保卡，在 `CustodyQrBox` 生成 `sep:custody:v1:...` 二维码，家属扫码或输 6 位码确认；打卡结束后先尝试直接完单。 | 5 分钟内错误核销 5 次触发 10 分钟锁定（`42901`）；物件仍为 `IN_CUSTODY` 时完单被硬拦截返回 `40904`。 |
| 2:15–2:50 | 陪诊员提交 50 元加时说明，切到家属侧确认。 | 审批前不计入总额，审批后原子累加显示基础价 + 50 元。 |
| 2:50–3:55 | 陪诊员发起归还、家属核销归还码并完单评 5 星；管理台 `Ctrl+K` 进入「物件存证验链」一键验链，再点击「导出 PDF 存证报告」（并展示纠纷仲裁中 `order_dispute_evidences` 举证照片）。 | 单物件展示 4 区块 `SHA-256` 链与中文 PDFBox 实时验链印章报告（本地完整性快照，非司法公证）；纠纷照片仍受订单对象级授权。 |
| 3:55–4:35 | 保持陪诊员会话，管理员拉黑该陪诊员后回原会话刷新大厅；在管理台点击「立即巡检」查看告警中心。 | 原 JWT 后续请求立返 `40303` 无需等过期；巡检幂等重跑新增 0 条。拉黑放最后以免影响前五幕。 |
| 4:35–5:00 | 展示已构建的 `client-uniapp/dist/build/mp-weixin`，在微信开发者工具导入该目录。 | 同一套代码编译 H5 与 `mp-weixin`；区分本地 H5、开发者工具预览与真机发布边界。 |

**数据库篡改反例**：不要改答辩现场订单，用隔离测试库运行下列集成测试：先验 4 块有效，再改写第 2 块 `payload_summary` 后断言 `valid=false`、`brokenSeqNo=2`。

```powershell
mvn -f backend/pom.xml '-Dtest=EndToEndEscortFlowIntegrationTest' test
```

**合规边界**：非临床、非公证、本地合成数据。系统不做诊疗、处方、代挂号或真实支付清算。

**小程序构建与连接**：在 `client-uniapp` 执行 `npm ci`、`npm run build:mp-weixin`。开发者工具通过登录页高级 API 地址或 `VITE_API_BASE_URL` 配置后端；本机回环地址不能直接用于手机。真机网络、微信请求域名和真实登录配置需另验，不把本地演示栈暴露到公网。

## 排障与复位

- **端口冲突**：默认后端不占 `8080`，Redis 不是硬前置；自定义服务端口后同步传给冒烟脚本。MySQL `3307` 冲突时修改 `.env` 的 `MYSQL_PORT`。
- **MySQL 不健康**：查看 `docker compose ps mysql` 与 `docker compose logs mysql`。H5 登录异常时清空 API 服务地址回到同源代理，并确认没有远端 `VITE_API_BASE_URL`。
- **复位合成数据**：确认不保留本地数据后执行以下命令；这会删除 Compose 项目数据卷。

```powershell
.\scripts\start-demo.ps1 -Stop
docker compose down --volumes
.\scripts\start-demo.ps1 -SkipBuild
```
