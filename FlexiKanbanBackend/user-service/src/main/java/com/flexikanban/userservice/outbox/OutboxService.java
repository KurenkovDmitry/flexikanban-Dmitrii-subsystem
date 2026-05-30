package com.flexikanban.userservice.outbox;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.proto.User;
import com.flexikanban.userservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Сервис для работы с outbox-событиями.
 *
 * <p>Назначение:
 * <ul>
 *   <li>создание и сохранение событий в outbox (saveEvent)</li>
 *   <li>ручная аварийная компенсация по неполному snapshot (rollbackAggregate)</li>
 * </ul>
 * </p>
 *
 * <p>Является частью Outbox Pattern:
 * бизнес-операция и событие должны фиксироваться в одной транзакции,
 * а отправка происходит асинхронно.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxService {

    /**
     * Репозиторий пользователей.
     *
     * <p>Используется при rollback для восстановления состояния.</p>
     */
    private final UserRepository userRepository;

    /**
     * Репозиторий outbox-событий.
     */
    private final OutboxRepository outboxRepository;

    /**
     * Сохраняет событие в outbox.
     *
     * <p>Алгоритм:
     * <ul>
     *   <li>конвертирует AppUser -> protobuf</li>
     *   <li>сериализует в byte[]</li>
     *   <li>кодирует в Base64</li>
     *   <li>сохраняет в БД</li>
     * </ul>
     * </p>
     *
     * @param aggregateType тип агрегата
     * @param aggregateId id агрегата (например userId)
     * @param eventType тип события
     * @param newUser состояние ПОСЛЕ изменения
     * @param oldUser состояние ДО изменения
     */
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void saveEvent(
            OutboxAggregateType aggregateType,
            String aggregateId,
            OutboxEventType eventType,
            AppUser newUser,
            AppUser oldUser
    ) {
        Instant now = Instant.now();
        OutboxEventType validatedEventType = requireEventType(eventType);
        validatePayloadContract(validatedEventType, newUser, oldUser);

        // Все contract-ошибки и ошибки сериализации хотим видеть как есть,
        // без маскировки под "проблему сохранения в БД".
        OutboxEvent event = OutboxEvent.builder()
                .aggregateType(requireAggregateType(aggregateType))
                .aggregateId(normalizeAggregateId(aggregateId))
                .type(validatedEventType)
                .payloadAfterBase64(serializePayload(newUser, "payloadAfter", validatedEventType))
                .payloadBeforeBase64(serializePayload(oldUser, "payloadBefore", validatedEventType))
                .status(OutboxStatus.PENDING)
                .retries(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        try {
            log.info(
                    "[OUTBOX] Saving event: aggregateType={}, type={}, aggregateId={}, status={}",
                    event.getAggregateType(),
                    event.getType(),
                    event.getAggregateId(),
                    event.getStatus()
            );

            outboxRepository.save(event);
            log.info("[OUTBOX] Event persisted successfully");
        } catch (Exception e) {
            log.error("[OUTBOX] Failed to save outbox event for aggregate {}", aggregateId, e);
            throw new IllegalStateException("Не удалось сохранить outbox-событие для агрегата " + aggregateId, e);
        }
    }

    /**
     * Жестко валидирует форму payload под тип outbox-события.
     *
     * <p>Это не даёт записать в БД логически битую запись,
     * где тип события и набор snapshot-ов противоречат друг другу.</p>
     */
    private void validatePayloadContract(OutboxEventType eventType, AppUser newUser, AppUser oldUser) {
        switch (eventType) {
            case CREATED -> {
                if (newUser == null) {
                    throw new IllegalStateException("CREATE outbox-событие должно содержать payloadAfter");
                }
                if (oldUser != null) {
                    throw new IllegalStateException("CREATE outbox-событие не должно содержать payloadBefore");
                }
            }
            case UPDATED -> {
                if (newUser == null) {
                    throw new IllegalStateException("UPDATE outbox-событие должно содержать payloadAfter");
                }
                if (oldUser == null) {
                    throw new IllegalStateException("UPDATE outbox-событие должно содержать payloadBefore");
                }
            }
            case DELETED -> {
                if (newUser != null) {
                    throw new IllegalStateException("DELETE outbox-событие не должно содержать payloadAfter");
                }
                if (oldUser == null) {
                    throw new IllegalStateException("DELETE outbox-событие должно содержать payloadBefore");
                }
            }
        }
    }

    /**
     * Выполняет ручную компенсацию бизнес-агрегата по сохранённому snapshot.
     *
     * <p>Нормальный publish/ack flow больше не вызывает этот метод автоматически.
     * Он оставлен как аварийный инструмент для ручного recovery,
     * потому что скрытый rollback при messaging failure противоречит Outbox Pattern
     * и опасен при неполном protobuf-снимке.</p>
     *
     * @param event outbox-событие
     */
    @Transactional(transactionManager = "transactionManager")
    public void rollbackAggregate(OutboxEvent event) {
        try {
            if (event == null) {
                log.warn("[OUTBOX] Rollback skipped: event is null");
                return;
            }

            if (event.getAggregateType() != OutboxAggregateType.USER) {
                log.warn("[OUTBOX] Rollback skipped for unsupported aggregate type {}", event.getAggregateType());
                return;
            }

            switch (event.getType()) {
                case CREATED -> rollbackCreate(event);
                case UPDATED -> rollbackUpdate(event);
                case DELETED -> rollbackDelete(event);
            }
        } catch (Exception e) {
            log.error("[OUTBOX] Rollback error for event {}", event == null ? null : event.getId(), e);
        }
    }

    /**
     * Rollback для CREATE.
     *
     * <p>Текущая логика:
     * НЕ удаляет пользователя.</p>
     *
     * <p>Причина:
     * пользователь уже может участвовать в других процессах.</p>
     */
    private void rollbackCreate(OutboxEvent event) {
        UUID userId = UUID.fromString(event.getAggregateId());
        log.warn("[OUTBOX] CREATE rollback skipped for user {} to preserve local account state", userId);
    }

    /**
     * Rollback для UPDATE.
     *
     * <p>Восстанавливает состояние пользователя из payloadBefore,
     * но делает это через обновление уже существующей managed-сущности,
     * а не через опасный {@code save(detachedSnapshot)}.</p>
     */
    private void rollbackUpdate(OutboxEvent event) throws Exception {
        restoreExistingUserFromBeforeSnapshot(event, "UPDATE");
    }

    /**
     * Rollback для DELETE.
     *
     * <p>Полноценное восстановление удалённого пользователя по текущему protobuf-снимку небезопасно:
     * в payload нет DataSecret, recentMessages и других локальных деталей.
     * Поэтому лучше явно зафиксировать ограничение, чем создавать «полуживую» учетную запись.</p>
     */
    private void rollbackDelete(OutboxEvent event) {
        log.error(
                "[OUTBOX] DELETE rollback skipped for event {}: protobuf snapshot is insufficient for safe account recreation",
                event.getId()
        );
    }

    /**
     * Конвертация AppUser -> protobuf.
     *
     * @param user доменная модель
     * @return protobuf модель
     */
    private User toProto(AppUser user) {
        String userId = requireUserId(user);
        String email = requireUserEmail(user);

        return User.newBuilder()
                .setId(userId)
                .setName(normalizeNullableText(user.getName()))
                .setAvatarUrl(normalizeNullableText(user.getAvatarUrl()))
                .setEmail(email)
                .setEnabled(user.isEnable())
                .setLocked(user.isLocked())
                .setEndedGame(user.isEndedGame())
                .setSafeMode(user.isSafeMode())
                .setTechnicalNewsletterSubscribed(user.isTechnicalNewsletterSubscribed())
                .putAllRoles(mapRoles(user.getRoles()))
                .build();
    }

    /**
     * Конвертация protobuf -> AppUser-снимок.
     *
     * <p>Важно:
     * текущий protobuf-контракт по-прежнему не содержит DataSecret и recentMessages,
     * поэтому восстановление остаётся частичным и подходит только для очень осторожной компенсации.</p>
     */
    private AppUser fromProto(User proto) {
        AppUser user = new AppUser();

        user.setId(UUID.fromString(proto.getId()));
        user.setName(normalizeNullableText(proto.getName()));
        user.setAvatarUrl(normalizeNullableText(proto.getAvatarUrl()));
        user.setEnable(proto.getEnabled());
        user.setLocked(proto.getLocked());
        user.setEndedGame(proto.getEndedGame());
        user.setSafeMode(proto.getSafeMode());
        user.setTechnicalNewsletterSubscribed(proto.getTechnicalNewsletterSubscribed());

        restoreWho(user, proto);
        restoreRoles(user, proto);

        return user;
    }

    /**
     * Сериализует снимок пользователя в Base64-представление protobuf.
     */
    private String serializePayload(AppUser user, String payloadLabel, OutboxEventType eventType) {
        if (user == null) {
            log.debug("[OUTBOX] {} is null -> {} skipped", payloadLabel, payloadLabel);
            return null;
        }

        byte[] bytes = toProto(user).toByteArray();
        String encodedPayload = Base64.getEncoder().encodeToString(bytes);

        log.debug("[OUTBOX] {} (Base64) length={} for {}", payloadLabel, encodedPayload.length(), eventType);
        return encodedPayload;
    }

    /**
     * Восстанавливает состояние уже существующего пользователя из payloadBefore.
     *
     * <p>Главная цель метода:
     * не делать {@code save(detachedSnapshot)} по частично собранной сущности,
     * потому что это может затереть связи или поля, которых нет в protobuf-снимке.</p>
     */
    private void restoreExistingUserFromBeforeSnapshot(OutboxEvent event, String rollbackKind) throws Exception {
        byte[] beforeBytes = event.getPayloadBefore();
        if (beforeBytes == null) {
            log.warn("[OUTBOX] {} rollback skipped: payloadBefore is empty for event {}", rollbackKind, event.getId());
            return;
        }

        User protoOld = User.parseFrom(beforeBytes);
        AppUser snapshotUser = fromProto(protoOld);

        AppUser persistentUser = userRepository.findById(snapshotUser.getId())
                .orElseThrow(() -> new IllegalStateException(
                        "Невозможно выполнить %s rollback: пользователь %s уже отсутствует".formatted(
                                rollbackKind,
                                snapshotUser.getId()
                        )
                ));

        applySnapshot(persistentUser, snapshotUser, protoOld);
        userRepository.save(persistentUser);

        log.info("[OUTBOX] Rolled back {} -> restored old state for user {}", rollbackKind, persistentUser.getId());
    }

    /**
     * Аккуратно переносит только те поля, которые реально есть в protobuf-снимке.
     *
     * <p>Секреты и другие внутренние детали, отсутствующие в snapshot-контракте,
     * не трогаем вообще, чтобы не терять данные существующей записи.</p>
     */
    private void applySnapshot(AppUser targetUser, AppUser snapshotUser, User protoSnapshot) {
        targetUser.setName(snapshotUser.getName());
        targetUser.setAvatarUrl(snapshotUser.getAvatarUrl());
        targetUser.setEnable(snapshotUser.isEnable());
        targetUser.setLocked(snapshotUser.isLocked());
        targetUser.setEndedGame(snapshotUser.isEndedGame());
        targetUser.setSafeMode(snapshotUser.isSafeMode());
        targetUser.setTechnicalNewsletterSubscribed(snapshotUser.isTechnicalNewsletterSubscribed());

        // Если email присутствует в snapshot, восстанавливаем и его.
        if (snapshotUser.getWho() != null && snapshotUser.getWho().getEmail() != null) {
            Who targetWho = targetUser.getWho();
            if (targetWho == null) {
                targetWho = new Who();
                targetUser.setWho(targetWho);
            }
            targetWho.setEmail(snapshotUser.getWho().getEmail());
        }

        // Для ролей учитываем совместимость с legacy-снимками:
        // если старый protobuf не прислал roles вовсе, существующие роли лучше не затирать.
        if (snapshotUser.getRoles() != null
                && snapshotUser.getRoles().getAppUserRole() != null
                && !snapshotUser.getRoles().getAppUserRole().isEmpty()) {
            Roles targetRoles = targetUser.getRoles();
            if (targetRoles == null) {
                targetRoles = new Roles();
                targetUser.setRoles(targetRoles);
            }
            targetRoles.setAppUserRole(snapshotUser.getRoles().getAppUserRole());
        }
    }

    /**
     * Восстанавливает email-связь пользователя из protobuf-снимка.
     */
    private void restoreWho(AppUser user, User proto) {
        String email = proto.getEmail() == null ? "" : proto.getEmail().trim();
        if (email.isEmpty()) {
            return;
        }

        Who who = new Who();
        who.setEmail(email);
        user.setWho(who);
    }

    /**
     * Восстанавливает роли пользователя из protobuf-снимка, если они там есть.
     */
    private void restoreRoles(AppUser user, User proto) {
        if (proto.getRolesMap().isEmpty()) {
            return;
        }

        Roles roles = new Roles();
        roles.setAppUserRole(new LinkedHashMap<>(proto.getRolesMap()));
        user.setRoles(roles);
    }

    /**
     * Преобразует внутреннюю модель ролей в строковую protobuf-карту.
     */
    private Map<String, String> mapRoles(Roles roles) {
        if (roles == null || roles.getAppUserRole() == null || roles.getAppUserRole().isEmpty()) {
            return Map.of();
        }

        LinkedHashMap<String, String> serializedRoles = new LinkedHashMap<>();
        roles.getAppUserRole().forEach((key, value) -> {
            String normalizedKey = key == null ? "" : key.trim();
            if (normalizedKey.isEmpty()) {
                return;
            }
            serializedRoles.put(normalizedKey, value == null ? "" : String.valueOf(value));
        });
        return serializedRoles;
    }

    /**
     * Проверяет, что событие действительно привязано к допустимому типу агрегата.
     */
    private OutboxAggregateType requireAggregateType(OutboxAggregateType aggregateType) {
        if (aggregateType == null) {
            throw new IllegalStateException("Тип агрегата outbox не должен быть null");
        }
        return aggregateType;
    }

    /**
     * Проверяет тип события перед сериализацией.
     */
    private OutboxEventType requireEventType(OutboxEventType eventType) {
        if (eventType == null) {
            throw new IllegalStateException("Тип outbox-события не должен быть null");
        }
        return eventType;
    }

    /**
     * Нормализует ID агрегата перед записью в outbox.
     */
    private String normalizeAggregateId(String rawAggregateId) {
        String normalizedAggregateId = rawAggregateId == null ? "" : rawAggregateId.trim();
        if (normalizedAggregateId.isEmpty()) {
            throw new IllegalStateException("ID агрегата outbox не должен быть пустым");
        }
        return normalizedAggregateId;
    }

    /**
     * Проверяет наличие обязательного userId для protobuf-снимка.
     */
    private String requireUserId(AppUser user) {
        if (user == null || user.getId() == null) {
            throw new IllegalStateException("Нельзя создать outbox payload без userId");
        }
        return user.getId().toString();
    }

    /**
     * Проверяет наличие обязательного email для protobuf-снимка.
     */
    private String requireUserEmail(AppUser user) {
        if (user == null || user.getWho() == null) {
            throw new IllegalStateException("Нельзя создать outbox payload без Who/email");
        }

        String normalizedEmail = user.getWho().getEmail() == null ? "" : user.getWho().getEmail().trim();
        if (normalizedEmail.isEmpty()) {
            throw new IllegalStateException("Нельзя создать outbox payload с пустым email");
        }
        return normalizedEmail;
    }

    /**
     * Нормализует nullable строку для protobuf.
     */
    private String normalizeNullableText(String value) {
        return value == null ? "" : value;
    }
}
