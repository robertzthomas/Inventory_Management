package org.application.service;

import org.application.entity.User;
import org.application.repo.UserRepository;
import org.application.security.EmailLinkToken;
import org.application.security.PasswordPolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
public class PasswordRecoveryService {

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    public PasswordRecoveryService(UserRepository users, JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.users = users;
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<ResetEmail> issue(String email) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        Optional<Long> userId = users.findIdByEmail(normalized);
        if (userId.isEmpty()) {
            return Optional.empty();
        }
        User user = users.findLockedById(userId.get()).orElse(null);
        if (user == null || !user.isEnabled()) {
            return Optional.empty();
        }

        // Hold the user lock across the cooldown check and token rotation.
        Integer recent = jdbc.queryForObject("""
                SELECT COUNT(*) FROM password_reset_tokens
                WHERE user_id = ? AND issued_at > UTC_TIMESTAMP(6) - INTERVAL 5 MINUTE
                """, Integer.class, user.getId());
        if (recent != null && recent > 0) {
            return Optional.empty();
        }
        String token = EmailLinkToken.generate();
        String tokenHash = EmailLinkToken.hash(token);
        int updated = jdbc.update("""
                UPDATE password_reset_tokens SET token_hash = ?, issued_at = UTC_TIMESTAMP(6),
                    expires_at = UTC_TIMESTAMP(6) + INTERVAL 30 MINUTE, used_at = NULL
                WHERE user_id = ?
                """, tokenHash, user.getId());
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO password_reset_tokens (user_id, token_hash, issued_at, expires_at)
                    VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) + INTERVAL 30 MINUTE)
                    """, user.getId(), tokenHash);
        }
        return Optional.of(new ResetEmail(user.getEmail(), token));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reset(String token, String password) {
        if (!EmailLinkToken.isValid(token)) {
            throw invalidLink();
        }
        PasswordPolicy.validate(password);
        String tokenHash = EmailLinkToken.hash(token);
        Long userId = jdbc.query("""
                SELECT user_id FROM password_reset_tokens
                WHERE token_hash = ? AND used_at IS NULL AND expires_at > UTC_TIMESTAMP(6)
                """, (row, index) -> row.getLong(1), tokenHash)
                .stream().findFirst().orElseThrow(this::invalidLink);
        User user = users.findLockedById(userId).filter(User::isEnabled).orElseThrow(this::invalidLink);
        if (jdbc.update("""
                UPDATE password_reset_tokens SET used_at = UTC_TIMESTAMP(6)
                WHERE user_id = ? AND token_hash = ? AND used_at IS NULL AND expires_at > UTC_TIMESTAMP(6)
                """, userId, tokenHash) != 1) {
            throw invalidLink();
        }
        user.replacePassword(passwords.encode(password));
    }

    private IllegalArgumentException invalidLink() {
        return new IllegalArgumentException("This password reset link is unavailable. Request a new one.");
    }

    public record ResetEmail(String email, String token) {
        @Override
        public String toString() {
            return "Password reset email delivery";
        }
    }
}
