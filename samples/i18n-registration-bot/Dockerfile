# Runtime image for the i18n-registration-bot sample.
#
# Build the jar first — the sample inherits from samples/pom.xml (samples-parent), which is not
# published, so it cannot be built inside this directory's Docker context:
#   mvn -f samples/pom.xml -pl i18n-registration-bot package -DskipTests
# then: docker compose up --build   (from samples/i18n-registration-bot)
FROM eclipse-temurin:21-jre

ENV TZ="Asia/Tashkent"
WORKDIR /app

COPY target/*.jar /app/app.jar

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
