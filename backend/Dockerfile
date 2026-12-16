# --- Etapa 1: build ---
FROM gradle:8-jdk21 AS build
WORKDIR /app
COPY .. .
RUN gradle bootJar --no-daemon -x test

# --- Etapa 2: rulare ---
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
EXPOSE 2004
ENTRYPOINT ["java", "-jar", "app.jar"]