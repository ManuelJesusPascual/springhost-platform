package com.springhost.api.services;

import com.springhost.api.dtos.AuthResponse;
import com.springhost.api.dtos.LoginRequest;
import com.springhost.api.dtos.RegisterRequest;
import com.springhost.api.entities.User;
import com.springhost.api.exceptions.BadRequestException;
import com.springhost.api.exceptions.ConflictException;
import com.springhost.api.repositories.UserRepository;
import com.springhost.api.utils.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final JwtUtil jwtUtil = new JwtUtil("test-secret-that-is-at-least-32-bytes-long", 60_000);
    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtUtil);
    }

    @Test
    void registerStoresHashedPasswordAndReturnsToken() {
        AuthResponse response = authService.register(new RegisterRequest("ana@example.com", "password123", "password123"));

        verify(userRepository).save(argThat(u ->
                u.getEmail().equals("ana@example.com")
                        && !u.getPasswordHash().equals("password123")
                        && passwordEncoder.matches("password123", u.getPasswordHash())));
        assertThat(jwtUtil.extractUsername(response.token())).isEqualTo("ana@example.com");
    }

    @Test
    void registerRejectsMismatchedPasswords() {
        assertThatThrownBy(() -> authService.register(new RegisterRequest("ana@example.com", "password123", "different1")))
                .isInstanceOf(BadRequestException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.existsByEmail("ana@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("ana@example.com", "password123", "password123")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        when(userRepository.findByEmail("ana@example.com")).thenReturn(Optional.of(user("password123")));

        AuthResponse response = authService.login(new LoginRequest("ana@example.com", "password123"));

        assertThat(jwtUtil.extractUsername(response.token())).isEqualTo("ana@example.com");
    }

    @Test
    void loginFailsTheSameWayForWrongPasswordAndUnknownEmail() {
        when(userRepository.findByEmail("ana@example.com")).thenReturn(Optional.of(user("password123")));

        assertThatThrownBy(() -> authService.login(new LoginRequest("ana@example.com", "wrong-password")))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "password123")))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
    }

    private User user(String rawPassword) {
        User user = new User();
        user.setEmail("ana@example.com");
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        return user;
    }
}
