package com.interview.simulator.config;

import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class AdminInitializer implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(AdminInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.username}")
    private String adminUsername;

    @Value("${app.admin.email}")
    private String adminEmail;

    @Value("${app.admin.password}")
    private String adminPassword;

    public AdminInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        Optional<User> existingAdmin = userRepository.findByUsername(adminUsername)
                .filter(user -> user.getRole() == UserRole.ADMIN);
        if (existingAdmin.isPresent()) {
            synchronizePassword(existingAdmin.get());
            return;
        }
        if (userRepository.existsByUsername(adminUsername) || userRepository.existsByEmail(adminEmail)) {
            logger.warn("Default admin username or email is already used by a non-admin account.");
            return;
        }
        createAdmin();
    }

    private void synchronizePassword(User admin) {
        if (passwordEncoder.matches(adminPassword, admin.getPasswordHash())) {
            logger.info("Default admin user already exists.");
            return;
        }
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        userRepository.save(admin);
        logger.info("Default admin password synchronized with configuration.");
    }

    private void createAdmin() {
        logger.info("Creating default admin user...");
        User admin = new User(adminUsername, adminEmail);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setRole(UserRole.ADMIN);
        userRepository.save(admin);
        logger.info("Default admin user created successfully.");
    }
}
