FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /project
COPY backend/pom.xml backend/
COPY backend/src backend/src
COPY frontend frontend
RUN mvn -B -ntp -f backend/pom.xml package
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /project/backend/target/restaurant-1.0.0.jar restaurant.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","restaurant.jar"]
