# Этап 1 - сборка
FROM maven:3.9.8-eclipse-temurin-21 AS build

WORKDIR /app

ENV MAVEN_OPTS="-Dhttp.keepAlive=false -Dmaven.wagon.http.retryHandler.count=5 -Dmaven.wagon.http.retryHandler.requestSentEnabled=true"

# Сначала копируем pom.xml отдельно, чтобы кешировать зависимости
COPY pom.xml .
RUN for i in 1 2 3 4 5; do \
      mvn dependency:go-offline -B -DskipTests && break; \
      echo "Retrying Maven dependency download ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

# Теперь копируем исходники
COPY src ./src

# Собираем jar (protobuf и gRPC код сгенерируется через protobuf-maven-plugin)
RUN for i in 1 2 3 4 5; do \
      mvn clean package -B -DskipTests && break; \
      echo "Retrying Maven build ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

# Этап 2 - запуск
FROM eclipse-temurin:21-jdk

WORKDIR /app

# Копируем готовый jar из build stage
COPY --from=build /app/target/email-service.jar app.jar

ENTRYPOINT ["java", "-jar", "app.jar"]
