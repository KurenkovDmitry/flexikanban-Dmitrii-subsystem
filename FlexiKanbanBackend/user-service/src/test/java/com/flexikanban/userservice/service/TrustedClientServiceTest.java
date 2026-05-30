package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.TrustedClientCreateRequest;
import com.flexikanban.userservice.model.TrustedClient;
import com.flexikanban.userservice.repository.TrustedClientRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TrustedClientServiceTest {

    @Mock
    private TrustedClientRepository trustedClientRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void createClientGeneratesClientIdAndSecretHash() {
        TrustedClientService service = new TrustedClientService(trustedClientRepository, passwordEncoder);
        TrustedClientCreateRequest request = new TrustedClientCreateRequest();
        request.setDisplayName("Integration server");

        when(trustedClientRepository.existsById(anyString())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed-secret");
        when(trustedClientRepository.save(any(TrustedClient.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TrustedClientService.IssuedTrustedClientSecret issued = service.createClient(request);

        assertNotNull(issued.clientSecret(), "expected.generatedSecret!=null actual.generatedSecret=null");
        assertTrue(issued.client().getClientId().startsWith("svc_"),
                "expected.clientIdPrefix=svc_ actual.clientId=%s".formatted(issued.client().getClientId()));
        assertEquals("hashed-secret", issued.client().getSecretHash(),
                "expected.secretHash=hashed-secret actual.secretHash=%s".formatted(issued.client().getSecretHash()));
        verify(passwordEncoder).encode(issued.clientSecret());
    }

    @Test
    void authenticateForIntrospectionReturnsTrueAndUpdatesLastUsedAt() {
        TrustedClientService service = new TrustedClientService(trustedClientRepository, passwordEncoder);
        TrustedClient client = new TrustedClient();
        client.setClientId("svc_demo");
        client.setSecretHash("hashed-secret");
        client.setActive(true);
        client.setAllowIntrospection(true);
        client.setLastUsedAt(Instant.EPOCH);

        // Репозиторий сразу пропускает только активных клиентов с allowIntrospection=true.
        when(trustedClientRepository.findByClientIdAndActiveTrueAndAllowIntrospectionTrue("svc_demo"))
                .thenReturn(Optional.of(client));
        when(passwordEncoder.matches("raw-secret", "hashed-secret")).thenReturn(true);
        when(trustedClientRepository.save(any(TrustedClient.class))).thenAnswer(invocation -> invocation.getArgument(0));

        boolean authenticated = service.authenticateForIntrospection("svc_demo", "raw-secret");

        assertTrue(authenticated, "expected.authenticated=true actual.authenticated=false");
        ArgumentCaptor<TrustedClient> captor = ArgumentCaptor.forClass(TrustedClient.class);
        verify(trustedClientRepository).save(captor.capture());
        assertTrue(captor.getValue().getLastUsedAt().isAfter(Instant.EPOCH),
                "expected.lastUsedAt>epoch actual.lastUsedAt=%s".formatted(captor.getValue().getLastUsedAt()));
    }

    @Test
    void authenticateForIntrospectionRejectsInactiveClient() {
        TrustedClientService service = new TrustedClientService(trustedClientRepository, passwordEncoder);

        // Неактивный клиент теперь вообще не должен пройти repository-filter.
        when(trustedClientRepository.findByClientIdAndActiveTrueAndAllowIntrospectionTrue("svc_demo"))
                .thenReturn(Optional.empty());

        boolean authenticated = service.authenticateForIntrospection("svc_demo", "raw-secret");

        assertFalse(authenticated, "expected.authenticated=false actual.authenticated=true");
    }
}
