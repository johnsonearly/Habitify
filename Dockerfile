# Builds the API and runs it as a small image. Settings come from environment variables; see .env.example.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q package -DskipTests && cp target/habit-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home app
WORKDIR /app
COPY --from=build /app.jar app.jar
USER app
# The host handles HTTPS and forwards to us, so its headers say which address people really use.
ENV SERVER_FORWARD_HEADERS_STRATEGY=framework
# Sized for a 512 MB server.
ENV JAVA_TOOL_OPTIONS="-XX:+UseSerialGC -XX:MaxRAMPercentage=50 -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
