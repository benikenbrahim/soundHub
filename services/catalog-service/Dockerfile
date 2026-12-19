FROM maven:3.9.11-eclipse-temurin-21-alpine AS build
WORKDIR /build/catalog-service
COPY catalog-service/pom.xml .
COPY catalog-service/src ./src
COPY service-access/src/main/java /build/service-access/src/main/java
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /build/catalog-service/target/*.jar app.jar
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
