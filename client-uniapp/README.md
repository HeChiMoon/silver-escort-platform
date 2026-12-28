# 银发陪诊移动端 · Stage 2 Slice B

使用 Node `24.11.1`。在本目录安装依赖：`npm install`。

- **H5 开发**：`npm run dev:h5`，端口 `5174`。`/api` 默认代理到本地 Spring Boot 的 `8080` 端口；通过 `VITE_PROXY_TARGET` 覆盖。H5 微信模拟登录需要后端启用 `WECHAT_MOCK_ENABLED`。
- **H5 构建**：`npm run build:h5`，产物在 `dist/build/h5/`。部署时同源转发 `/api`，关闭 SSE 路径上的代理缓冲；也可以配置 `VITE_API_BASE_URL`，或在登录页输入可访问的 API 源站。跨源访问需要后端允许对应的 H5 来源。
- **小程序构建**：`npm run build:mp-weixin`，将 `dist/build/mp-weixin/` 导入微信开发者工具。仓库不填写 AppID；真实微信登录需要在开发者工具中填写自己的 AppID，并在后端配置对应的微信登录参数。真机访问需要可访问的 HTTPS API 域名、微信平台合法域名配置以及登录页 API 地址（或通过 `VITE_API_BASE_URL` 在构建时提供）。
- **本地验证**：`npm run test` 和 `npm run typecheck`。演示账号可在登录页填充；后端须已加载杭州演示数据。

非临床就诊协助与物件存证，不提供医学诊断或代挂号。


## ???????

? `dist/build/mp-weixin` ??????????AppID ????????????????????????? API ????????
