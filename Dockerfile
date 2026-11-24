# Etapa 1: compila el .war con Maven y Java 21 (y pasa los tests)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
COPY db ./db
RUN mvn -B package

# Etapa 2: Tomcat 10 con Java 21, solo con el .war ya compilado
FROM tomcat:10.1-jdk21-temurin
RUN rm -rf /usr/local/tomcat/webapps/*
COPY --from=build /app/target/*.war /usr/local/tomcat/webapps/ROOT.war
RUN mkdir -p /data/uploads
EXPOSE 8080