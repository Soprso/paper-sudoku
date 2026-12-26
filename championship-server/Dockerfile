# Build context must be the repository root. No Android SDK or credentials required.
FROM gradle:9.4.1-jdk21 AS builder
WORKDIR /home/gradle/project
COPY --chown=gradle:gradle championship-server/ championship-server/
COPY --chown=gradle:gradle championship/ championship/
COPY --chown=gradle:gradle app/src/main/java/ app/src/main/java/
USER gradle
RUN gradle -p championship-server --no-daemon --max-workers=2 --info test :championship:test installDist

FROM eclipse-temurin:21-jre
WORKDIR /srv
COPY --from=builder /home/gradle/project/championship-server/build/install/championship-server/ /srv/
USER 10001:10001
ENV PORT=8080
EXPOSE 8080
ENTRYPOINT ["java","-XX:+UseSerialGC","-XX:ActiveProcessorCount=2","-Xms32m","-Xmx210m","-Xss512k","-XX:MaxDirectMemorySize=64m","-XX:+ExitOnOutOfMemoryError","-cp","/srv/lib/*","paper.server.MainKt"]
