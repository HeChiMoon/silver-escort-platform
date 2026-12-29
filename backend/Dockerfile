ARG BASE_REGISTRY=
FROM ${BASE_REGISTRY}maven:3.9.9-eclipse-temurin-21 AS builder

ARG MAVEN_MIRROR_URL=https://maven.aliyun.com/repository/public
RUN if [ -n "$MAVEN_MIRROR_URL" ]; then mkdir -p /root/.m2 && printf '%s\n' '<settings><mirrors><mirror><id>custom-mirror</id><mirrorOf>*</mirrorOf><url>'"$MAVEN_MIRROR_URL"'</url></mirror></mirrors></settings>' > /root/.m2/settings.xml; fi
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -DskipTests package

FROM ${BASE_REGISTRY}eclipse-temurin:21-jre-jammy AS runtime
ARG APT_MIRROR=
RUN if [ -n "$APT_MIRROR" ]; then sed -i "s|http://archive.ubuntu.com/ubuntu|${APT_MIRROR}|g; s|http://security.ubuntu.com/ubuntu|${APT_MIRROR}|g" /etc/apt/sources.list; fi \
    && apt-get update && apt-get install -y --no-install-recommends fonts-wqy-zenhei curl && rm -rf /var/lib/apt/lists/*
ENV TZ=Asia/Shanghai
RUN useradd --uid 10001 --create-home appuser && mkdir -p /app/uploads && chown -R appuser:appuser /app
COPY --from=builder /build/target/silver-escort-backend-*.jar /app/app.jar
USER appuser
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=5 CMD curl -fsS http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:--Xms128m -Xmx320m -XX:+UseSerialGC} -jar /app/app.jar"]
