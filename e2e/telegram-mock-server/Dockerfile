# Build the jar first: mvn -f e2e/telegram-mock-server/pom.xml package -DskipTests
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY target/telegram-mock-server.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
