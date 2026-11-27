package com.springhost.api.utils;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long";
    private final JwtUtil jwtUtil = new JwtUtil(SECRET, 60_000);

    @Test
    void generatedTokenContainsSubjectAndIsValidForThatUser() {
        String token = jwtUtil.generateToken("ana@example.com");

        assertThat(jwtUtil.extractUsername(token)).isEqualTo("ana@example.com");
        assertThat(jwtUtil.isTokenValid(token, user("ana@example.com"))).isTrue();
        assertThat(jwtUtil.isTokenValid(token, user("other@example.com"))).isFalse();
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String foreign = new JwtUtil("another-secret-that-is-also-32-bytes-long", 60_000)
                .generateToken("ana@example.com");

        assertThatThrownBy(() -> jwtUtil.extractUsername(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredToken() {
        String expired = new JwtUtil(SECRET, -1_000).generateToken("ana@example.com");

        assertThatThrownBy(() -> jwtUtil.extractUsername(expired)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void refusesSecretShorterThan256Bits() {
        assertThatThrownBy(() -> new JwtUtil("too-short", 60_000)).isInstanceOf(WeakKeyException.class);
    }

    private static User user(String email) {
        return (User) User.withUsername(email).password("x").authorities("USER").build();
    }
}
