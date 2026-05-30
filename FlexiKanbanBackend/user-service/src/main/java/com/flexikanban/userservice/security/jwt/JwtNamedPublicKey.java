package com.flexikanban.userservice.security.jwt;

import java.security.PublicKey;

/**
 * Именованная verification public key.
 *
 * <p>Используется как минимальная связка между вычисленным/сконфигурированным `kid`
 * и самим public key. На этом типе строятся и внутренняя карта verification keys,
 * и публичный JWKS-ответ.</p>
 *
 * @param keyId строковый идентификатор ключа (`kid`), который попадёт в JWT header и JWKS
 * @param publicKey RSA public key, которым проверяем подпись токена или публикуем его наружу
 */
record JwtNamedPublicKey(String keyId, PublicKey publicKey) {
}
