# Этап 1 - сборка
FROM maven:3.9.8-eclipse-temurin-21 AS build

ARG MAVEN_REPO_URL=https://repo.maven.apache.org/maven2

# Установка protoc и плагина для gRPC Java
RUN apt-get update && apt-get install -y --no-install-recommends protobuf-compiler wget unzip \
    && wget --tries=5 --waitretry=5 --retry-connrefused https://repo.maven.apache.org/maven2/io/grpc/protoc-gen-grpc-java/1.64.0/protoc-gen-grpc-java-1.64.0-linux-x86_64.exe \
    -O /usr/local/bin/protoc-gen-grpc-java \
    && chmod +x /usr/local/bin/protoc-gen-grpc-java \
    && rm -rf /var/lib/apt/lists/*

RUN printf '%s\n' \
    '<?xml version="1.0" encoding="UTF-8"?>' \
    '<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"' \
    '          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"' \
    '          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0 https://maven.apache.org/xsd/settings-1.0.0.xsd">' \
    '  <mirrors>' \
    '    <mirror>' \
    '      <id>build-central</id>' \
    '      <name>Build Central Mirror</name>' \
    "      <url>${MAVEN_REPO_URL}</url>" \
    '      <mirrorOf>central</mirrorOf>' \
    '    </mirror>' \
    '  </mirrors>' \
    '</settings>' \
    > /tmp/settings.xml

WORKDIR /app

ENV MAVEN_OPTS="-Djava.net.preferIPv4Stack=true -Dhttp.keepAlive=false -Dmaven.resolver.transport=wagon -Dmaven.wagon.http.retryHandler.count=5 -Dmaven.wagon.http.retryHandler.requestSentEnabled=true"

COPY pom.xml .
RUN for i in 1 2 3 4 5; do \
      mvn -s /tmp/settings.xml dependency:go-offline -B -DskipTests && break; \
      echo "Retrying Maven dependency download ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

COPY src ./src
RUN for i in 1 2 3 4 5; do \
      mvn -s /tmp/settings.xml clean package -B -DskipTests && break; \
      echo "Retrying Maven build ($i/5)..." >&2; \
      sleep 5; \
      if [ "$i" -eq 5 ]; then exit 1; fi; \
    done

# Этап 2 - запуск
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/user-service.jar app.jar

# Ограничиваем использование памяти JVM внутри контейнера
ENV JAVA_TOOL_OPTIONS="-Xms128m -Xmx384m -XX:MaxDirectMemorySize=128m -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "app.jar"]
