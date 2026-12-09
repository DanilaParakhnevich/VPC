FROM gradle:8.14-jdk21 AS builder

WORKDIR /app

COPY . .

RUN gradle :photo-service:quarkusBuild -x test --no-daemon --parallel

FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && addgroup --system --gid 1000 appgroup \
    && adduser --system --uid 1000 --gid 1000 appuser \
    && mkdir -p /var/log/photo-service \
    && chown -R appuser:appgroup /var/log/photo-service

COPY --from=builder /app/photo-service/build/quarkus-app /app

USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-Xmx200m", "-jar", "quarkus-run.jar"]
