# Email Sender - SMTP

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Sender](README.md)
- Разделы: [config](config.md) | [kafka](kafka.md) | [smtp](smtp.md)


Отправка писем
- Используется JavaMailSender с настройками из spring.mail.*.
- Поддерживаются несколько аккаунтов (spring.mail.accounts).

Где смотреть
- EmailService: ../../../email-sender/src/main/java/com/flexikanban/emailsender/service/EmailService.java
- Конфиг: ../../../email-sender/src/main/resources/application.yml
