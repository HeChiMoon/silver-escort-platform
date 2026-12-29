# Stage 5 Docker Deployment

This guide deploys the backend, MySQL, Redis, H5 client, and admin console on a small cloud host in about ten minutes.

## 1. Prepare the host

Use a Linux host with two vCPUs, 2 GB RAM, Docker Engine, and the Compose plugin. Keep at least 8 GB of free disk for images, MySQL, Redis, and uploaded evidence. Open only the gateway port during the first smoke check; keep MySQL, Redis, and backend private to the Compose network.

## 2. Create production settings

Copy `.env.prod.example` to `.env.prod` on the host and replace every `replace-with-` value with a unique random secret. Strict production defaults are `SWAGGER_ENABLED=false`, `WECHAT_MOCK_ENABLED=false`, and `VITE_ENABLE_DEMO=false`. For an online demo, use `WECHAT_MOCK_ENABLED=true` and `VITE_ENABLE_DEMO=true`; never reuse those demo credentials for a real service.

Compose reads `.env` by default, so load the file explicitly:

```sh
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --build
```

The gateway listens on `GATEWAY_PORT`, defaulting to `18088`. The other services have no host ports and are reachable only through `sep_prod_net`.

## 3. Tune for 2C2G

The production Compose limits reserve approximately 1.06 GB for the application services: MySQL 420 MB, backend 512 MB, Redis 64 MB, and Nginx 64 MB. Java defaults to `-Xms128m -Xmx320m -XX:+UseSerialGC`; keep this setting on a 2C2G host. Avoid parallel image builds on the host and stop unused containers before deployment.

For a cloud host that is too small to build safely, build on the local PC and stream images over SSH:

```sh
docker build -t silver-escort-backend:prod ./backend
docker build -t silver-escort-gateway:prod -f deploy/nginx/Dockerfile .
docker save silver-escort-backend:prod | gzip | ssh user@your-domain.example.com 'gunzip | docker load'
docker save silver-escort-gateway:prod | gzip | ssh user@your-domain.example.com 'gunzip | docker load'
```

Then set the Compose services to use the loaded images and start without rebuilding. The SSH command is an operational template; use your cloud provider account and host policy.

## 4. HTTPS and WeChat checklist

Copy `deploy/nginx/https.conf.example` into the gateway Nginx configuration, replace `your-domain.example.com`, and provision certificates with Certbot. Confirm the HTTP listener redirects to HTTPS and that HSTS is enabled only after HTTPS works.

For WeChat, add the HTTPS domain to the Mini Program request and upload allowlists, use the exact production origin in the API address panel when needed, configure the real `WECHAT_APPID` and `WECHAT_APPSECRET`, and keep `WECHAT_MOCK_ENABLED=false`. Verify the callback/request domain, TLS chain, certificate renewal, and `/api/` requests from the Mini Program runtime.

## 5. Verify and operate

Check containers and gateway routing:

```sh
docker compose --env-file .env.prod -f docker-compose.prod.yml ps
python -B scripts/smoke-e2e.py --gateway-url http://127.0.0.1:18088
python -B scripts/smoke-e2e.py --gateway-url https://your-domain.example.com --allow-remote --skip-wechat-mock
```

The smoke test checks client and admin HTML, blocked Swagger routes, login and order workflows, one-use tickets, SSE, PDF export, custody handover, charges, rating, and the custody hash chain.

## 6. Backup and reset

Back up the MySQL volume and uploaded evidence before upgrades. A simple maintenance window is:

```sh
docker compose --env-file .env.prod -f docker-compose.prod.yml exec mysql mysqldump -uroot -p silver_escort > backup.sql
docker run --rm -v sep_prod_uploads:/data -v "$PWD":/backup alpine tar czf /backup/uploads.tgz -C /data .
```

To reset a disposable demo, stop the stack and remove only the named volumes after confirming the data is not needed:

```sh
docker compose --env-file .env.prod -f docker-compose.prod.yml down --volumes
```

Do not use the reset operation for production data.
