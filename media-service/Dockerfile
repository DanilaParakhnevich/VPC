FROM gradle:8.14-jdk21 AS builder

WORKDIR /app

COPY . .

RUN gradle :media-service:quarkusBuild -x test --no-daemon --parallel

FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl ffmpeg \
    && rm -rf /var/lib/apt/lists/* \
    && addgroup --system --gid 1000 appgroup \
    && adduser --system --uid 1000 appuser \
    && mkdir -p /var/log/media-service \
    && chown -R appuser:appgroup /var/log/media-service

COPY --from=builder /app/media-service/build/quarkus-app /app

USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-Xmx200m", "-jar", "quarkus-run.jar"]
