FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY server/pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY server/src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/shop-server.jar /app/shop-server.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/shop-server.jar"]
