package com.flexikanban.userservice.grpc;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.proto.UserSyncRequest;
import com.flexikanban.userservice.proto.UserSyncResponse;
import com.flexikanban.userservice.repository.AppUserRepository;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserSyncGrpcServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-03-27T12:00:00Z");

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private StreamObserver<UserSyncResponse> responseObserver;

    private UserSyncGrpcService userSyncGrpcService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        userSyncGrpcService = new UserSyncGrpcService(appUserRepository, fixedClock);
    }

    @Test
    void syncUsersFullSyncSortsUsersNormalizesNullableFieldsAndUsesMaxUpdatedAt() {
        AppUser newerUser = buildUser(
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                null,
                " newer@example.com ",
                null,
                false,
                LocalDateTime.of(2026, 3, 27, 11, 30)
        );
        AppUser olderUser = buildUser(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "Иван",
                "older@example.com",
                "/avatars/1.png",
                true,
                LocalDateTime.of(2026, 3, 27, 10, 15)
        );
        // Репозиторий теперь сам отдаёт full sync уже в стабильном порядке.
        when(appUserRepository.findAllByOrderByUpdatedAtAscIdAsc()).thenReturn(List.of(olderUser, newerUser));

        userSyncGrpcService.syncUsers(
                UserSyncRequest.newBuilder().setFullSync(true).build(),
                responseObserver
        );

        ArgumentCaptor<UserSyncResponse> responseCaptor = ArgumentCaptor.forClass(UserSyncResponse.class);
        verify(responseObserver).onNext(responseCaptor.capture());
        verify(responseObserver).onCompleted();
        verify(responseObserver, never()).onError(any());

        UserSyncResponse response = responseCaptor.getValue();
        assertEquals(2, response.getUsersCount(), "expected.usersCount=2 actual.usersCount=%d".formatted(response.getUsersCount()));
        assertEquals("00000000-0000-0000-0000-000000000001", response.getUsers(0).getId(),
                "expected.firstUserId=00000000-0000-0000-0000-000000000001 actual.firstUserId=%s".formatted(response.getUsers(0).getId()));
        assertEquals("older@example.com", response.getUsers(0).getEmail(),
                "expected.firstUserEmail=older@example.com actual.firstUserEmail=%s".formatted(response.getUsers(0).getEmail()));
        assertTrue(response.getUsers(0).getSafeMode(),
                "expected.firstUserSafeMode=true actual.firstUserSafeMode=%s".formatted(response.getUsers(0).getSafeMode()));
        assertTrue(response.getUsers(0).getTechnicalNewsletterSubscribed(),
                "expected.firstUserTechnicalNewsletter=true actual.firstUserTechnicalNewsletter=%s"
                        .formatted(response.getUsers(0).getTechnicalNewsletterSubscribed()));
        assertEquals("", response.getUsers(1).getName(),
                "expected.secondUserName='' actual.secondUserName=%s".formatted(response.getUsers(1).getName()));
        assertEquals("", response.getUsers(1).getAvatarUrl(),
                "expected.secondUserAvatar='' actual.secondUserAvatar=%s".formatted(response.getUsers(1).getAvatarUrl()));
        assertEquals("newer@example.com", response.getUsers(1).getEmail(),
                "expected.secondUserEmail=newer@example.com actual.secondUserEmail=%s".formatted(response.getUsers(1).getEmail()));
        assertEquals(false, response.getUsers(1).getTechnicalNewsletterSubscribed(),
                "expected.secondUserTechnicalNewsletter=false actual.secondUserTechnicalNewsletter=%s"
                        .formatted(response.getUsers(1).getTechnicalNewsletterSubscribed()));
        assertEquals("2026-03-27T11:30:00Z", response.getSyncTimestamp(),
                "expected.syncTimestamp=2026-03-27T11:30:00Z actual.syncTimestamp=%s".formatted(response.getSyncTimestamp()));
    }

    @Test
    void syncUsersFullSyncIgnoresClientWatermarkAndDoesNotUseIncrementalLookup() {
        AppUser user = buildUser(
                UUID.fromString("00000000-0000-0000-0000-000000000010"),
                "Full Sync User",
                "fullsync@example.com",
                null,
                false,
                LocalDateTime.of(2026, 3, 27, 11, 45)
        );
        when(appUserRepository.findAllByOrderByUpdatedAtAscIdAsc()).thenReturn(List.of(user));

        userSyncGrpcService.syncUsers(
                UserSyncRequest.newBuilder()
                        .setFullSync(true)
                        .setLastSyncTimestamp("2026-03-01T00:00:00Z")
                        .build(),
                responseObserver
        );

        ArgumentCaptor<UserSyncResponse> responseCaptor = ArgumentCaptor.forClass(UserSyncResponse.class);
        verify(responseObserver).onNext(responseCaptor.capture());
        verify(responseObserver).onCompleted();
        verify(responseObserver, never()).onError(any());
        verify(appUserRepository).findAllByOrderByUpdatedAtAscIdAsc();
        verify(appUserRepository, never()).findByUpdatedAtAfterOrderByUpdatedAtAscIdAsc(any());

        UserSyncResponse response = responseCaptor.getValue();
        assertEquals(1, response.getUsersCount(), "expected.usersCount=1 actual.usersCount=%d".formatted(response.getUsersCount()));
        assertEquals("00000000-0000-0000-0000-000000000010", response.getUsers(0).getId(),
                "expected.userId=00000000-0000-0000-0000-000000000010 actual.userId=%s".formatted(response.getUsers(0).getId()));
        assertEquals("2026-03-27T11:45:00Z", response.getSyncTimestamp(),
                "expected.syncTimestamp=2026-03-27T11:45:00Z actual.syncTimestamp=%s".formatted(response.getSyncTimestamp()));
    }

    @Test
    void syncUsersReturnsInvalidArgumentForMalformedTimestamp() {
        userSyncGrpcService.syncUsers(
                UserSyncRequest.newBuilder()
                        .setFullSync(false)
                        .setLastSyncTimestamp("not-an-instant")
                        .build(),
                responseObserver
        );

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(responseObserver).onError(errorCaptor.capture());
        verify(responseObserver, never()).onNext(any());
        verify(responseObserver, never()).onCompleted();

        Status status = Status.fromThrowable(errorCaptor.getValue());
        assertEquals(Status.Code.INVALID_ARGUMENT, status.getCode(),
                "expected.grpcStatus=INVALID_ARGUMENT actual.grpcStatus=%s".formatted(status.getCode()));
        assertEquals("last_sync_timestamp must be ISO-8601 instant", status.getDescription(),
                "expected.description=last_sync_timestamp must be ISO-8601 instant actual.description=%s".formatted(status.getDescription()));
    }

    @Test
    void syncUsersEchoesPreviousWatermarkWhenIncrementalBatchIsEmpty() {
        // Для incremental sync сервис использует уже отсортированный серверный lookup.
        when(appUserRepository.findByUpdatedAtAfterOrderByUpdatedAtAscIdAsc(LocalDateTime.of(2026, 3, 27, 9, 0)))
                .thenReturn(List.of());

        userSyncGrpcService.syncUsers(
                UserSyncRequest.newBuilder()
                        .setFullSync(false)
                        .setLastSyncTimestamp("2026-03-27T09:00:00Z")
                        .build(),
                responseObserver
        );

        ArgumentCaptor<UserSyncResponse> responseCaptor = ArgumentCaptor.forClass(UserSyncResponse.class);
        verify(responseObserver).onNext(responseCaptor.capture());
        verify(responseObserver).onCompleted();
        verify(responseObserver, never()).onError(any());

        UserSyncResponse response = responseCaptor.getValue();
        assertEquals(0, response.getUsersCount(), "expected.usersCount=0 actual.usersCount=%d".formatted(response.getUsersCount()));
        assertEquals("2026-03-27T09:00:00Z", response.getSyncTimestamp(),
                "expected.syncTimestamp=2026-03-27T09:00:00Z actual.syncTimestamp=%s".formatted(response.getSyncTimestamp()));
    }

    @Test
    void syncUsersUsesPrimaryJpaTransactionManagerExplicitly() throws NoSuchMethodException {
        Method method = UserSyncGrpcService.class.getMethod(
                "syncUsers",
                UserSyncRequest.class,
                StreamObserver.class
        );

        // Проверяем именно аннотацию на gRPC entrypoint:
        // при двух TransactionManager в контексте неявный выбор уже небезопасен.
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertNotNull(transactional,
                "input.method=syncUsers expected.transactionalAnnotation=true actual.transactionalAnnotation=false");
        assertEquals("transactionManager", transactional.transactionManager(),
                "input.method=syncUsers expected.transactionManager=transactionManager actual.transactionManager=%s"
                        .formatted(transactional.transactionManager()));
        assertTrue(transactional.readOnly(),
                "input.method=syncUsers expected.readOnly=true actual.readOnly=%s".formatted(transactional.readOnly()));
    }

    private static AppUser buildUser(UUID userId, String name, String email, String avatarUrl, boolean safeMode, LocalDateTime updatedAt) {
        AppUser user = new AppUser();
        user.setId(userId);
        user.setName(name);
        user.setAvatarUrl(avatarUrl);
        user.setSafeMode(safeMode);
        user.setTechnicalNewsletterSubscribed(safeMode);
        user.setEnable(true);
        user.setLocked(false);
        user.setEndedGame(false);
        user.setUpdatedAt(updatedAt);

        Who who = new Who();
        who.setId(userId);
        who.setEmail(email);
        who.setAppUser(user);
        user.setWho(who);
        return user;
    }
}
