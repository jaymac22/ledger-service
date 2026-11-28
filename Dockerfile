# --- build stage ---
FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY settings.gradle.kts build.gradle.kts ./
RUN gradle --no-daemon dependencies > /dev/null
COPY src src
RUN gradle --no-daemon bootJar -x test && \
    java -Djarmode=tools -jar build/libs/ledger-service-*.jar extract --layers --launcher --destination extracted
# --- runtime stage ---
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 1001 ledger
WORKDIR /app
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER ledger
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
