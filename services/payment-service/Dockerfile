FROM maven:3.9.11-eclipse-temurin-21-alpine AS build
WORKDIR /build/payment-service
COPY payment-service/pom.xml .
COPY payment-service/src ./src
COPY payment-messaging/src/main/java /build/payment-messaging/src/main/java
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /build/payment-service/target/*.jar app.jar
USER 10001:10001
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]
