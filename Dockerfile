FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY dashboard-service/pom.xml dashboard-service/
COPY work-order-service/pom.xml work-order-service/
COPY inventory-service/pom.xml inventory-service/
COPY customer-service/pom.xml customer-service/
COPY api-gateway/pom.xml api-gateway/
COPY dashboard-service/src/main dashboard-service/src/main
COPY work-order-service/src/main work-order-service/src/main
COPY inventory-service/src/main inventory-service/src/main
COPY customer-service/src/main customer-service/src/main
COPY api-gateway/src/main api-gateway/src/main
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:25-jre
ARG MODULE
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/*.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]
