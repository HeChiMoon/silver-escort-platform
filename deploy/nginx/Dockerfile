ARG BASE_REGISTRY=
FROM ${BASE_REGISTRY}node:24-alpine AS builder

ARG NPM_REGISTRY=https://registry.npmmirror.com
ARG VITE_ENABLE_DEMO=false
WORKDIR /build
COPY admin-web/package*.json admin-web/
RUN cd admin-web && npm ci --registry=${NPM_REGISTRY}
COPY admin-web admin-web
RUN cd admin-web && VITE_BASE_PATH=/admin/ VITE_ENABLE_DEMO=${VITE_ENABLE_DEMO} npm run build
COPY client-uniapp/package*.json client-uniapp/
RUN cd client-uniapp && npm ci --registry=${NPM_REGISTRY}
COPY client-uniapp client-uniapp
RUN cd client-uniapp && VITE_ENABLE_DEMO=${VITE_ENABLE_DEMO} npm run build:h5

FROM ${BASE_REGISTRY}nginx:1.27-alpine AS runtime
COPY --from=builder /build/client-uniapp/dist/build/h5/ /usr/share/nginx/html/
COPY --from=builder /build/admin-web/dist/ /usr/share/nginx/html/admin/
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
