package com.flexikanban.userservice.service;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.DataSecret;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Base64;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordServiceTest {

    private static final Pattern TEMP_PASSWORD_PATTERN = Pattern.compile("^[A-Za-z0-9]{10}$");

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private PasswordService passwordService;

    @Test
    void setNewPasswordStoresSaltAndEncodedPassword() {
        AppUser user = createUserWithSecret();
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-password");

        passwordService.setNewPassword(user, "ValidPass1");

        ArgumentCaptor<String> saltedCaptor = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder).encode(saltedCaptor.capture());

        String saltedInput = saltedCaptor.getValue();
        String salt = user.getDataSecret().getSalt();

        assertNotNull(salt, "input.password=ValidPass1 expected.salt!=null actual.salt=null");
        assertTrue(saltedInput.endsWith("ValidPass1"), "input.password=ValidPass1 expected.encoderInputSuffix=ValidPass1 actual.encoderInput=%s".formatted(saltedInput));
        assertTrue(saltedInput.startsWith(salt), "input.password=ValidPass1 expected.encoderInputPrefix=salt actual.salt=%s actual.encoderInput=%s".formatted(salt, saltedInput));
        assertEquals("encoded-password", user.getDataSecret().getPassword(), "input.password=ValidPass1 expected.storedHash=encoded-password actual.storedHash=%s".formatted(user.getDataSecret().getPassword()));
    }

    @Test
    void setNewPasswordRejectsWeakPassword() {
        AppUser user = createUserWithSecret();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> passwordService.setNewPassword(user, "weak"));
        assertEquals("Пароль должен быть от 8 до 100 символов", ex.getMessage(), "input.password=weak expected.message='Пароль должен быть от 8 до 100 символов' actual.message='%s'".formatted(ex.getMessage()));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void setNewPasswordRejectsNullUser() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> passwordService.setNewPassword(null, "ValidPass1"));

        assertEquals("Пользователь не должен быть null", ex.getMessage(),
                "expected.message='Пользователь не должен быть null' actual.message='%s'".formatted(ex.getMessage()));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void setTemporaryPasswordDoesNotValidateAndStoresEncodedPassword() {
        AppUser user = createUserWithSecret();
        when(passwordEncoder.encode(anyString())).thenReturn("temp-encoded");

        assertDoesNotThrow(() -> passwordService.setTemporaryPassword(user, "x"), "input.password=x expected.exception=null actual.exception!=null");

        verify(passwordEncoder).encode(anyString());
        assertEquals("temp-encoded", user.getDataSecret().getPassword(), "input.password=x expected.storedHash=temp-encoded actual.storedHash=%s".formatted(user.getDataSecret().getPassword()));
        assertNotNull(user.getDataSecret().getSalt(), "input.password=x expected.salt!=null actual.salt=null");
    }

    @Test
    void setTemporaryPasswordRejectsBlankPassword() {
        AppUser user = createUserWithSecret();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> passwordService.setTemporaryPassword(user, "   "));

        assertEquals("Временный пароль не должен быть пустым", ex.getMessage(),
                "expected.message='Временный пароль не должен быть пустым' actual.message='%s'".formatted(ex.getMessage()));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void setNewPasswordCreatesDataSecretWhenMissing() {
        AppUser user = new AppUser();
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-password");

        passwordService.setNewPassword(user, "ValidPass1");

        assertNotNull(user.getDataSecret(), "input.user.dataSecret=null expected.dataSecret!=null actual.dataSecret=null");
        assertNotNull(user.getDataSecret().getSalt(), "input.user.dataSecret=null expected.salt!=null actual.salt=null");
        assertEquals("encoded-password", user.getDataSecret().getPassword(),
                "input.user.dataSecret=null expected.storedHash=encoded-password actual.storedHash=%s".formatted(user.getDataSecret().getPassword()));
        assertSame(user, user.getDataSecret().getAppUser(),
                "input.user.dataSecret=null expected.secret.appUser=user actual.secret.appUser!=user");
    }

    @Test
    void setTemporaryPasswordCreatesDataSecretWhenMissing() {
        AppUser user = new AppUser();
        when(passwordEncoder.encode(anyString())).thenReturn("temp-encoded");

        passwordService.setTemporaryPassword(user, "x");

        assertNotNull(user.getDataSecret(), "input.user.dataSecret=null expected.dataSecret!=null actual.dataSecret=null");
        assertNotNull(user.getDataSecret().getSalt(), "input.user.dataSecret=null expected.salt!=null actual.salt=null");
        assertEquals("temp-encoded", user.getDataSecret().getPassword(),
                "input.user.dataSecret=null expected.storedHash=temp-encoded actual.storedHash=%s".formatted(user.getDataSecret().getPassword()));
        assertSame(user, user.getDataSecret().getAppUser(),
                "input.user.dataSecret=null expected.secret.appUser=user actual.secret.appUser!=user");
    }

    @Test
    void generateSaltReturnsBase64AndLooksRandom() {
        String salt1 = passwordService.generateSalt();
        String salt2 = passwordService.generateSalt();

        assertNotNull(salt1, "expected.salt1!=null actual.salt1=null");
        assertNotNull(salt2, "expected.salt2!=null actual.salt2=null");
        assertNotEquals(salt1, salt2, "expected.salt1!=salt2 actual.salt1=%s actual.salt2=%s".formatted(salt1, salt2));

        byte[] bytes = Base64.getDecoder().decode(salt1);
        assertEquals(16, bytes.length, "input.salt=%s expected.decodedBytesLength=16 actual.decodedBytesLength=%d".formatted(salt1, bytes.length));
    }

    @Test
    void generateTemporaryPasswordReturnsTenAlnumCharacters() {
        String password = passwordService.generateTemporaryPassword();

        assertEquals(10, password.length(), "expected.length=10 actual.length=%d actual.password=%s".formatted(password.length(), password));
        assertTrue(TEMP_PASSWORD_PATTERN.matcher(password).matches(), "expected.pattern=%s actual.password=%s".formatted(TEMP_PASSWORD_PATTERN.pattern(), password));
    }

    @Test
    void generateTemporaryPasswordProducesOnlyAllowedCharactersAcrossManyRuns() {
        for (int i = 0; i < 100; i++) {
            String password = passwordService.generateTemporaryPassword();
            assertTrue(
                    TEMP_PASSWORD_PATTERN.matcher(password).matches(),
                    "input.iteration=%d expected.pattern=%s actual.password=%s".formatted(i, TEMP_PASSWORD_PATTERN.pattern(), password)
            );
        }
    }

    @Test
    void generateTemporaryPasswordAlwaysContainsUpperLowerAndDigit() {
        for (int i = 0; i < 100; i++) {
            String password = passwordService.generateTemporaryPassword();

            assertTrue(password.chars().anyMatch(Character::isUpperCase),
                    "input.iteration=%d expected.uppercase=true actual.password=%s".formatted(i, password));
            assertTrue(password.chars().anyMatch(Character::isLowerCase),
                    "input.iteration=%d expected.lowercase=true actual.password=%s".formatted(i, password));
            assertTrue(password.chars().anyMatch(Character::isDigit),
                    "input.iteration=%d expected.digit=true actual.password=%s".formatted(i, password));
        }
    }

    private static AppUser createUserWithSecret() {
        AppUser user = new AppUser();
        DataSecret secret = new DataSecret();
        secret.setAppUser(user);
        user.setDataSecret(secret);
        return user;
    }
}
