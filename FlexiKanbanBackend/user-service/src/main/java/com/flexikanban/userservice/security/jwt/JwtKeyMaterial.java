package com.flexikanban.userservice.security.jwt;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.List;
import java.util.Map;

/**
 * Полный набор key material после чтения JWT-конфига.
 *
 * <p>Record держит сразу всё согласованное состояние:
 * active private/public key, активный `kid`, lookup-таблицу для валидации
 * и упорядоченный список ключей для JWKS-публикации.</p>
 *
 * @param privateKey приватный RSA-ключ, которым подписываются новые access/refresh токены
 * @param activePublicKey активный public key, соответствующий `privateKey`
 * @param activeKeyId `kid` активного ключа, который ставится в header новых JWT
 * @param publicKeysById неизменяемая карта `kid -> public key` для проверки входящих токенов
 * @param orderedPublicKeys упорядоченный список public keys, где первый элемент считается active key
 */
record JwtKeyMaterial(
        PrivateKey privateKey,
        PublicKey activePublicKey,
        String activeKeyId,
        Map<String, PublicKey> publicKeysById,
        List<JwtNamedPublicKey> orderedPublicKeys
) {
    /**
     * Замораживаем коллекции на входе, чтобы после инициализации provider не получить
     * случайную внешнюю мутацию verification key set или порядка публикации JWKS.
     */
    JwtKeyMaterial {
        publicKeysById = Map.copyOf(publicKeysById);
        orderedPublicKeys = List.copyOf(orderedPublicKeys);
    }
}
