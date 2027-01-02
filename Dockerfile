# The jar is the same for every platform, so it is built once on the builder's own.
FROM --platform=$BUILDPLATFORM eclipse-temurin:17.0.21.1_2-jdk-noble AS build
WORKDIR /build

# Dependencies change rarely, so they are downloaded in a layer of their own.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies --configuration runtimeClasspath

COPY src/main src/main
RUN ./gradlew --no-daemon bootJar \
    && java -Djarmode=tools -jar build/libs/*-SNAPSHOT.jar extract \
        --layers --application-filename gateway.jar --destination /layers \
    && mkdir /logs

# No RUN from here on, so building for ARM needs no emulator.
FROM eclipse-temurin:17.0.21.1_2-jre-noble
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./

# The only folder it may write to. A volume mounted here gets the same owner.
COPY --from=build --chown=10001:10001 /logs /logs

# Not root. The files stay owned by root, so the application can't change itself.
USER 10001:10001
EXPOSE 8090

# Spring Boot opens the port only when it is ready.
HEALTHCHECK --interval=5s --timeout=2s --start-period=30s --retries=3 \
    CMD ["bash", "-c", "</dev/tcp/127.0.0.1/8090"]

# No shell in between, so the JVM itself gets the signal to stop.
ENTRYPOINT ["java", "-jar", "gateway.jar"]
