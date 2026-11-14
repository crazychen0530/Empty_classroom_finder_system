FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY backend backend
COPY frontend frontend
RUN mvn -B -ntp -f backend/pom.xml package
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/backend/target/classroom-system-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
