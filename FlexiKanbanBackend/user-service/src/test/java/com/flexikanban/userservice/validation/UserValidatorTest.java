package com.flexikanban.userservice.validation;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Who;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserValidatorTest {

    @Test
    void validateNameAcceptsBoundaryAndCyrillic() {
        String min = "Д1";
        String max = "A".repeat(50);

        assertDoesNotThrow(() -> UserValidator.validateName(min), "input=%s expected.valid=true actual.valid=false".formatted(min));
        assertDoesNotThrow(() -> UserValidator.validateName(max), "input.length=%d expected.valid=true actual.valid=false".formatted(max.length()));
    }

    @Test
    void validateNameRejectsNull() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateName(null));
        assertEquals("Имя не может быть пустым", ex.getMessage(), "input=null expected.message='Имя не может быть пустым' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void validateNameRejectsBlank() {
        String input = "   ";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateName(input));
        assertEquals("Имя не может быть пустым", ex.getMessage(), "input=%s expected.message='Имя не может быть пустым' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateNameRejectsTooShort() {
        String input = "A";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateName(input));
        assertEquals("Имя должно быть от 2 до 50 символов", ex.getMessage(), "input.length=%d expected.message='Имя должно быть от 2 до 50 символов' actual.message='%s'".formatted(input.length(), ex.getMessage()));
    }

    @Test
    void validateNameRejectsTooLong() {
        String input = "B".repeat(51);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateName(input));
        assertEquals("Имя должно быть от 2 до 50 символов", ex.getMessage(), "input.length=%d expected.message='Имя должно быть от 2 до 50 символов' actual.message='%s'".formatted(input.length(), ex.getMessage()));
    }

    @Test
    void validateNameRejectsUnsupportedUnicodeSymbols() {
        String input = "Дима😊";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateName(input));
        assertEquals("Имя содержит недопустимые символы", ex.getMessage(), "input=%s expected.message='Имя содержит недопустимые символы' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateEmailAcceptsStandardAndPlusAlias() {
        assertDoesNotThrow(() -> UserValidator.validateEmail("user@example.com"), "input=user@example.com expected.valid=true actual.valid=false");
        assertDoesNotThrow(() -> UserValidator.validateEmail("user.name+tag@example.co"), "input=user.name+tag@example.co expected.valid=true actual.valid=false");
    }

    @Test
    void validateEmailAcceptsInternationalizedDomain() {
        assertDoesNotThrow(() -> UserValidator.validateEmail("user@пример.рф"), "input=user@пример.рф expected.valid=true actual.valid=false");
    }

    @Test
    void validateEmailRejectsNull() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateEmail(null));
        assertEquals("Неверный email", ex.getMessage(), "input=null expected.message='Неверный email' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void validateEmailRejectsInvalidFormat() {
        String input = "invalid-email";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateEmail(input));
        assertEquals("Неверный email", ex.getMessage(), "input=%s expected.message='Неверный email' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateEmailRejectsCyrillicLocalPart() {
        String input = "тест@example.com";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateEmail(input));
        assertEquals("Неверный email", ex.getMessage(), "input=%s expected.message='Неверный email' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateEmailRejectsConsecutiveDotsInDomain() {
        String input = "user@example..com";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateEmail(input));
        assertEquals("Неверный email", ex.getMessage(), "input=%s expected.message='Неверный email' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateImageUrlAcceptsSupportedExtensions() {
        assertDoesNotThrow(() -> UserValidator.validateImageUrl("https://cdn.example.com/avatar.png"), "input=https://cdn.example.com/avatar.png expected.valid=true actual.valid=false");
        assertDoesNotThrow(() -> UserValidator.validateImageUrl("http://cdn.example.com/avatar.webp"), "input=http://cdn.example.com/avatar.webp expected.valid=true actual.valid=false");
    }

    @Test
    void validateImageUrlAcceptsUppercaseExtensionAndQuery() {
        String input = "https://cdn.example.com/avatar.PNG?size=200";
        assertDoesNotThrow(() -> UserValidator.validateImageUrl(input), "input=%s expected.valid=true actual.valid=false".formatted(input));
    }

    @Test
    void validateImageUrlRejectsNull() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateImageUrl(null));
        assertEquals("Некорректный URL аватарки", ex.getMessage(), "input=null expected.message='Некорректный URL аватарки' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void validateImageUrlRejectsTooLong() {
        String input = "http://example.com/" + "a".repeat(490) + ".png";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateImageUrl(input));
        assertEquals("Некорректный URL аватарки", ex.getMessage(), "input.length=%d expected.message='Некорректный URL аватарки' actual.message='%s'".formatted(input.length(), ex.getMessage()));
    }

    @Test
    void validateImageUrlRejectsWrongScheme() {
        String input = "ftp://cdn.example.com/avatar.png";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateImageUrl(input));
        assertEquals("Некорректный URL аватарки", ex.getMessage(), "input=%s expected.message='Некорректный URL аватарки' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateImageUrlRejectsUserInfo() {
        String input = "https://user:secret@cdn.example.com/avatar.png";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateImageUrl(input));
        assertEquals("Некорректный URL аватарки", ex.getMessage(), "input=%s expected.message='Некорректный URL аватарки' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validatePasswordAcceptsStrongLatinPassword() {
        String input = "StrongPass1";
        assertDoesNotThrow(() -> UserValidator.validatePassword(input), "input=%s expected.valid=true actual.valid=false".formatted(input));
    }

    @Test
    void validatePasswordAcceptsRussianUppercaseWithLatinLowercaseAndDigits() {
        String input = "Яstrong1";
        assertDoesNotThrow(() -> UserValidator.validatePassword(input), "input=%s expected.valid=true actual.valid=false".formatted(input));
    }

    @Test
    void validatePasswordAcceptsCyrillicLowercase() {
        String input = "Яяяяяяя1";
        assertDoesNotThrow(() -> UserValidator.validatePassword(input), "input=%s expected.valid=true actual.valid=false".formatted(input));
    }

    @Test
    void validatePasswordRejectsNull() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(null));
        assertEquals("Пароль должен быть от 8 до 100 символов", ex.getMessage(), "input=null expected.message='Пароль должен быть от 8 до 100 символов' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsTooShort() {
        String input = "Aa1bbb";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен быть от 8 до 100 символов", ex.getMessage(), "input.length=%d expected.message='Пароль должен быть от 8 до 100 символов' actual.message='%s'".formatted(input.length(), ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsTooLong() {
        String input = "A" + "b".repeat(99) + "1";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен быть от 8 до 100 символов", ex.getMessage(), "input.length=%d expected.message='Пароль должен быть от 8 до 100 символов' actual.message='%s'".formatted(input.length(), ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsWithoutUppercase() {
        String input = "lowercase1";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен содержать хотя бы одну заглавную букву", ex.getMessage(), "input=%s expected.message='Пароль должен содержать хотя бы одну заглавную букву' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsWithoutDigit() {
        String input = "NoDigitsHere";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен содержать хотя бы одну цифру", ex.getMessage(), "input=%s expected.message='Пароль должен содержать хотя бы одну цифру' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsWithoutLowercase() {
        String input = "UPPERCASE1";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен содержать хотя бы одну строчную букву", ex.getMessage(), "input=%s expected.message='Пароль должен содержать хотя бы одну строчную букву' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validatePasswordRejectsWithoutAnyLowercase() {
        String input = "ЯЯЯЯЯЯЯ1";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validatePassword(input));
        assertEquals("Пароль должен содержать хотя бы одну строчную букву", ex.getMessage(), "input=%s expected.message='Пароль должен содержать хотя бы одну строчную букву' actual.message='%s'".formatted(input, ex.getMessage()));
    }

    @Test
    void validateNewUserAcceptsValidUser() {
        AppUser user = new AppUser();
        user.setName("Иван");
        Who who = new Who();
        who.setEmail("ivan@example.com");
        user.setWho(who);

        assertDoesNotThrow(() -> UserValidator.validateNewUser(user), "input=user(name=Иван,email=ivan@example.com) expected.valid=true actual.valid=false");
    }

    @Test
    void validateNewUserRejectsMissingWho() {
        AppUser user = new AppUser();
        user.setName("Иван");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateNewUser(user));
        assertEquals("Email обязателен", ex.getMessage(), "input=user(name=Иван,who=null) expected.message='Email обязателен' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void validateNewUserRejectsNullUser() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> UserValidator.validateNewUser(null));
        assertEquals("Пользователь обязателен", ex.getMessage(), "input.user=null expected.message='Пользователь обязателен' actual.message='%s'".formatted(ex.getMessage()));
    }
}
