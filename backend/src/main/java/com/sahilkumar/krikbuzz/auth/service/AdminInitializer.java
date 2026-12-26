package com.sahilkumar.krikbuzz.auth.service;

import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import com.sahilkumar.krikbuzz.user.entity.Role;
import com.sahilkumar.krikbuzz.user.entity.User;
import com.sahilkumar.krikbuzz.user.repository.UserRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first admin from ADMIN_EMAIL / ADMIN_PASSWORD. There is no built-in default account. */
@Slf4j
@Component
@ConditionalOnRole("api")
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private final AppProperties props;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Admin admin = props.admin();
        if (admin.email() == null || admin.email().isBlank() || admin.password() == null || admin.password().isBlank()) {
            log.info("ADMIN_EMAIL/ADMIN_PASSWORD not set; no admin account provisioned");
            return;
        }
        if (admin.password().length() < 12) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least 12 characters");
        }
        String email = AuthService.normalizeEmail(admin.email());
        User existing = users.findByNormalizedEmail(email).orElse(null);
        if (existing != null) {
            if (existing.getRole() != Role.ADMIN) {
                log.warn("ADMIN_EMAIL already belongs to a FAN account; it was not promoted");
            }
            return;
        }
        try {
            users.saveAndFlush(new User("Administrator", email, encoder.encode(admin.password()), Role.ADMIN, clock.instant()));
            log.info("Admin account provisioned");
        } catch (DataIntegrityViolationException raced) {
            log.info("Admin account already provisioned by another instance");
        }
    }
}
