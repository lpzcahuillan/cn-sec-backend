FROM maven:3.9.9-eclipse-temurin-17 AS buildstage

WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src /app/src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:17-jre

WORKDIR /app

COPY --from=buildstage /app/target/ms-consumidor-1.0.0.jar /app/app.jar

EXPOSE 8081

ENTRYPOINT ["java", "-Xmx256m", "-jar", "/app/app.jar"]
