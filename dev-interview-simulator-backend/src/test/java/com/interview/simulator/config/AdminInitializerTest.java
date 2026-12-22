package com.interview.simulator.config;

import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminInitializerTest {

    private static final String USERNAME = "admin-test";
    private static final String EMAIL = "admin@example.test";
    private static final String CONFIGURED_PASSWORD = "nouveau-mot-de-passe";
    private static final String OLD_PASSWORD = "ancien-mot-de-passe";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private AdminInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new AdminInitializer(userRepository, passwordEncoder);
        ReflectionTestUtils.setField(initializer, "adminUsername", USERNAME);
        ReflectionTestUtils.setField(initializer, "adminEmail", EMAIL);
        ReflectionTestUtils.setField(initializer, "adminPassword", CONFIGURED_PASSWORD);
    }

    @Test
    void createsAdminWhenMissing() {
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.empty());

        initializer.run();

        verify(userRepository).save(any(User.class));
    }

    @Test
    void synchronizesPasswordWhenConfigurationChanged() {
        User admin = adminWithPassword(OLD_PASSWORD);
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(admin));

        initializer.run();

        assertThat(passwordEncoder.matches(CONFIGURED_PASSWORD, admin.getPasswordHash())).isTrue();
        verify(userRepository).save(admin);
    }

    @Test
    void keepsPasswordWhenAlreadyInSync() {
        User admin = adminWithPassword(CONFIGURED_PASSWORD);
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(admin));

        initializer.run();

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void neverTouchesNonAdminAccountWithSameUsername() {
        User member = new User(USERNAME, EMAIL);
        member.setPasswordHash(passwordEncoder.encode(OLD_PASSWORD));
        member.setRole(UserRole.USER);
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(member));
        when(userRepository.existsByUsername(USERNAME)).thenReturn(true);

        initializer.run();

        assertThat(passwordEncoder.matches(OLD_PASSWORD, member.getPasswordHash())).isTrue();
        verify(userRepository, never()).save(any(User.class));
    }

    private User adminWithPassword(String password) {
        User admin = new User(USERNAME, EMAIL);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setRole(UserRole.ADMIN);
        return admin;
    }
}
