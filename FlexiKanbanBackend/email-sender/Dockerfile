FROM maven:3.9.8-eclipse-temurin-21 AS build

WORKDIR /app

ENV MAVEN_OPTS="-Dhttp.keepAlive=false -Dmaven.wagon.http.retryHandler.count=5 -Dmaven.wagon.http.retryHandler.requestSentEnabled=true"

# Скачиваем зависимости отдельно, чтобы кешировать слой
COPY pom.xml .
RUN for i in 1 2 3 4 5; do \
      mvn dependency:go-offline -B -DskipTests && break; \
      echo "Retrying Maven dependency download ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

# Копируем исходники и собираем проект
COPY src ./src
RUN for i in 1 2 3 4 5; do \
      mvn package -B -DskipTests && break; \
      echo "Retrying Maven build ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

FROM eclipse-temurin:21-jre
WORKDIR /app

# Копируем JAR из стадии сборки
COPY --from=build /app/target/email-sender.jar app.jar

# Проверяем содержимое JAR (для отладки)
RUN jar tf app.jar | grep EmailSenderApplication || echo "Класс не найден в JAR"

ENTRYPOINT ["java", "-jar", "app.jar"]
