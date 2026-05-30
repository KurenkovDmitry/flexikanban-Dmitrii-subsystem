package com.flexikanban.userservice.grpc;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.proto.User;
import com.flexikanban.userservice.proto.UserSyncRequest;
import com.flexikanban.userservice.proto.UserSyncResponse;
import com.flexikanban.userservice.proto.UserSyncServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.springframework.transaction.annotation.Transactional;

import com.flexikanban.userservice.repository.AppUserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * gRPC сервис для синхронизации пользователей.
 *
 * <p>Назначение:</p>
 * <ul>
 *   <li>поддерживает full sync и incremental sync для внутренних сервисов;</li>
 *   <li>возвращает стабильный и повторяемый порядок пользователей;</li>
 *   <li>выдает детерминированный watermark для следующего sync-цикла;</li>
 *   <li>не отдает наружу сырые Java-исключения, а маппит их в gRPC status codes.</li>
 * </ul>
 */
@Slf4j
@GrpcService
@RequiredArgsConstructor
public class UserSyncGrpcService extends UserSyncServiceGrpc.UserSyncServiceImplBase {

    /**
     * Допустимое расхождение клиентских часов вперед относительно сервера.
     *
     * <p>Небольшой запас нужен, чтобы не ронять sync из-за минимального clock skew,
     * но при этом не принимать заведомо некорректные future timestamp.</p>
     */
    private static final long MAX_ACCEPTED_CLOCK_SKEW_SECONDS = 60L;

    /**
     * Репозиторий пользователей.
     */
    private final AppUserRepository appUserRepository;

    /**
     * Единый источник текущего времени сервиса.
     */
    private final Clock clock;

    /**
     * Основной метод синхронизации пользователей.
     *
     * <p>Алгоритм:</p>
     * <ol>
     *   <li>валидирует режим full/incremental и timestamp запроса;</li>
     *   <li>читает пользователей из БД;</li>
     *   <li>стабильно сортирует ответ;</li>
     *   <li>маппит сущности в protobuf-модель;</li>
     *   <li>возвращает watermark для следующего sync-цикла.</li>
     * </ol>
     *
     * @param request параметры синхронизации
     * @param responseObserver gRPC observer для ответа
     */
    @Override
    // Здесь нужна именно обычная JPA-транзакция для чтения из PostgreSQL.
    // Если оставить менеджер неявным, Spring при наличии KafkaTransactionManager
    // начнёт падать на runtime с NoUniqueBeanDefinitionException.
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public void syncUsers(UserSyncRequest request, StreamObserver<UserSyncResponse> responseObserver) {
        Instant requestStartedAt = Instant.now(clock);
        UserSyncRequest safeRequest = request == null ? UserSyncRequest.newBuilder().build() : request;

        try {
            // Сначала разбираем режим синхронизации и валидируем watermark клиента,
            // чтобы любые ошибки формата поймать до обращения в базу данных.
            SyncQuery syncQuery = resolveSyncQuery(safeRequest, requestStartedAt);

            // Загружаем и стабильно сортируем пользователей,
            // чтобы одинаковый набор данных всегда возвращался в одинаковом порядке.
            List<AppUser> users = loadUsers(syncQuery);
            List<User> grpcUsers = users.stream()
                    .map(this::mapToGrpcUser)
                    .toList();

            // Watermark строим по реально отданным данным,
            // а не по текущему времени, чтобы не пропускать обновления между запросами.
            Instant nextSyncTimestamp = resolveNextSyncTimestamp(users, syncQuery, requestStartedAt);

            UserSyncResponse response = UserSyncResponse.newBuilder()
                    .addAllUsers(grpcUsers)
                    .setSyncTimestamp(nextSyncTimestamp.toString())
                    .build();

            log.info(
                    "gRPC user sync completed: fullSync={} requestTimestampPresent={} usersReturned={} nextSyncTimestamp={}",
                    syncQuery.fullSync(),
                    syncQuery.requestTimestampProvided(),
                    grpcUsers.size(),
                    nextSyncTimestamp
            );
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException ex) {
            // Ошибки в параметрах запроса возвращаем как INVALID_ARGUMENT,
            // чтобы клиент мог исправить входные данные без анализа stack trace.
            log.warn(
                    "gRPC user sync rejected due to invalid request: fullSync={} lastSyncTimestamp={}",
                    safeRequest.getFullSync(),
                    safeRequest.getLastSyncTimestamp()
            );
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(ex.getMessage())
                    .asRuntimeException());
        } catch (Exception ex) {
            // Внутренние ошибки не раскрываем наружу подробно,
            // но пишем в серверный лог для диагностики.
            log.error("gRPC user sync failed", ex);
            responseObserver.onError(Status.INTERNAL
                    .withDescription("User sync failed")
                    .asRuntimeException());
        }
    }

    /**
     * Разбирает запрос синхронизации и валидирует timestamp incremental-режима.
     *
     * @param request безопасный protobuf-запрос
     * @param requestStartedAt время начала обработки на сервере
     * @return описание текущего sync-запроса
     */
    private SyncQuery resolveSyncQuery(UserSyncRequest request, Instant requestStartedAt) {
        String rawLastSyncTimestamp = request.getLastSyncTimestamp() == null
                ? ""
                : request.getLastSyncTimestamp().trim();

        // При full sync timestamp из запроса сейчас намеренно игнорируем,
        // чтобы не ломать обратную совместимость существующего контракта.
        if (request.getFullSync() || rawLastSyncTimestamp.isEmpty()) {
            return new SyncQuery(true, null, !rawLastSyncTimestamp.isEmpty());
        }

        Instant parsedLastSyncTimestamp = parseLastSyncTimestamp(rawLastSyncTimestamp, requestStartedAt);
        return new SyncQuery(false, parsedLastSyncTimestamp, true);
    }

    /**
     * Загружает пользователей для текущего режима синхронизации.
     *
     * @param syncQuery описание full/incremental режима
     * @return стабильно отсортированный список пользователей
     */
    private List<AppUser> loadUsers(SyncQuery syncQuery) {
        if (syncQuery.fullSync()) {
            // Для full sync теперь берём уже отсортированный список прямо из БД,
            // чтобы не гонять лишнюю сортировку в памяти JVM.
            // Серверный limit здесь намеренно не добавляем:
            // текущий unary protobuf-контракт не умеет курсоры/pagination/server streaming,
            // и одностороннее ограничение silently потеряло бы часть пользователей в bootstrap full sync.
            return appUserRepository.findAllByOrderByUpdatedAtAscIdAsc();
        }

        // Для incremental sync используем тот же детерминированный порядок,
        // но уже с серверной фильтрацией по watermark.
        LocalDateTime lastSyncTime = LocalDateTime.ofInstant(syncQuery.lastSyncTimestamp(), ZoneOffset.UTC);
        return appUserRepository.findByUpdatedAtAfterOrderByUpdatedAtAscIdAsc(lastSyncTime);
    }

    /**
     * Валидирует timestamp клиента для incremental sync.
     *
     * @param rawTimestamp строка из grpc-запроса
     * @param requestStartedAt время старта обработки запроса
     * @return распарсенный {@link Instant}
     */
    private Instant parseLastSyncTimestamp(String rawTimestamp, Instant requestStartedAt) {
        final Instant parsedTimestamp;
        try {
            parsedTimestamp = Instant.parse(rawTimestamp);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("last_sync_timestamp must be ISO-8601 instant", ex);
        }

        Instant maxAcceptedTimestamp = requestStartedAt.plusSeconds(MAX_ACCEPTED_CLOCK_SKEW_SECONDS);
        if (parsedTimestamp.isAfter(maxAcceptedTimestamp)) {
            throw new IllegalArgumentException("last_sync_timestamp must not be too far in the future");
        }
        return parsedTimestamp;
    }

    /**
     * Вычисляет watermark для следующего sync-цикла.
     *
     * <p>Если в ответе есть пользователи, берем максимальный {@code updatedAt} среди них.
     * Если ответ пустой, возвращаем предыдущий watermark клиента,
     * а при full sync без данных используем время старта запроса.</p>
     *
     * @param users пользователи, реально попавшие в ответ
     * @param syncQuery описание full/incremental режима
     * @param requestStartedAt время старта обработки запроса
     * @return timestamp, который клиент должен сохранить как следующий watermark
     */
    private Instant resolveNextSyncTimestamp(List<AppUser> users, SyncQuery syncQuery, Instant requestStartedAt) {
        Instant fallbackTimestamp = syncQuery.lastSyncTimestamp() != null
                ? syncQuery.lastSyncTimestamp()
                : requestStartedAt;

        return users.stream()
                .map(AppUser::getUpdatedAt)
                .filter(updatedAt -> updatedAt != null)
                .map(updatedAt -> updatedAt.toInstant(ZoneOffset.UTC))
                .max(Instant::compareTo)
                .orElse(fallbackTimestamp);
    }

    /**
     * Преобразует сущность {@link AppUser} в protobuf-модель {@link User}.
     *
     * <p>Все необязательные строковые поля нормализуются в пустую строку,
     * а обязательные поля валидируются до сборки protobuf-ответа.</p>
     *
     * @param appUser пользователь из БД
     * @return protobuf-модель пользователя
     */
    private User mapToGrpcUser(AppUser appUser) {
        String userId = requireUserId(appUser);
        String email = requireUserEmail(appUser, userId);

        return User.newBuilder()
                // Идентификатор обязателен для всех downstream сервисов.
                .setId(userId)

                // Пустая строка безопаснее для protobuf-контракта, чем null.
                .setName(normalizeNullableText(appUser == null ? null : appUser.getName()))
                .setAvatarUrl(normalizeNullableText(appUser == null ? null : appUser.getAvatarUrl()))

                // Email считаем обязательной частью sync-контракта.
                .setEmail(email)

                // Бинарные флаги передаем как есть.
                .setLocked(appUser != null && appUser.isLocked())
                .setEnabled(appUser != null && appUser.isEnable())
                .setEndedGame(appUser != null && appUser.isEndedGame())
                .setSafeMode(appUser != null && appUser.isSafeMode())
                .setTechnicalNewsletterSubscribed(appUser != null && appUser.isTechnicalNewsletterSubscribed())

                // roles маппим null-safe, не пропуская null-значения в protobuf map.
                .putAllRoles(mapRoles(appUser == null ? null : appUser.getRoles()))
                .build();
    }

    /**
     * Нормализует роли пользователя для protobuf-ответа.
     *
     * @param roles сущность ролей пользователя
     * @return безопасная строковая карта ролей
     */
    private Map<String, String> mapRoles(Roles roles) {
        if (roles == null || roles.getAppUserRole() == null || roles.getAppUserRole().isEmpty()) {
            return Collections.emptyMap();
        }

        LinkedHashMap<String, String> grpcRoles = new LinkedHashMap<>();
        roles.getAppUserRole().forEach((key, value) -> {
            // Пустой или null ключ в protobuf map не имеет смысла,
            // поэтому такие элементы тихо отбрасываем.
            String normalizedKey = key == null ? "" : key.trim();
            if (normalizedKey.isEmpty()) {
                return;
            }
            grpcRoles.put(normalizedKey, value == null ? "" : String.valueOf(value));
        });
        return grpcRoles;
    }

    /**
     * Проверяет, что у пользователя есть обязательный id.
     *
     * @param appUser пользователь из БД
     * @return строковый UUID пользователя
     */
    private String requireUserId(AppUser appUser) {
        if (appUser == null || appUser.getId() == null) {
            throw new IllegalStateException("User sync payload contains user without id");
        }
        return appUser.getId().toString();
    }

    /**
     * Проверяет, что у пользователя есть обязательный email.
     *
     * @param appUser пользователь из БД
     * @param userId уже нормализованный id пользователя для диагностики
     * @return email без внешних пробелов
     */
    private String requireUserEmail(AppUser appUser, String userId) {
        Who who = appUser.getWho();
        if (who == null) {
            throw new IllegalStateException("User sync payload contains user without who relation: " + userId);
        }

        String email = who.getEmail() == null ? "" : who.getEmail().trim();
        if (email.isEmpty()) {
            throw new IllegalStateException("User sync payload contains user without email: " + userId);
        }
        return email;
    }

    /**
     * Нормализует nullable строку для protobuf.
     *
     * @param value исходное строковое значение
     * @return пустая строка вместо null и trimmed-значение для непустых данных
     */
    private String normalizeNullableText(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Локальная структура, в которой хранится уже разобранный sync-запрос.
     *
     * @param fullSync true для полного sync
     * @param lastSyncTimestamp предыдущий watermark клиента для incremental sync
     * @param requestTimestampProvided был ли timestamp передан в запросе вообще
     */
    private record SyncQuery(boolean fullSync, Instant lastSyncTimestamp, boolean requestTimestampProvided) {
    }
}
