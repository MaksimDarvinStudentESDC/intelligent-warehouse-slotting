FROM maven:3.9-eclipse-temurin-25@sha256:93b8a14ea2f412782e4e842651273b4d903e35cc496284f178fbbe2d67d00976 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src/ src/
RUN mvn -B -ntp -Dmaven.test.skip=true package && cp target/*.jar /workspace/app.jar

FROM build AS baseline
CMD ["java", "-jar", "/workspace/app.jar"]

FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a AS runtime-base
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

FROM runtime-base AS ci-runtime
COPY --from=ci_artifact /app.jar /app/app.jar

FROM runtime-base AS runtime
COPY --from=build /workspace/app.jar /app/app.jar
