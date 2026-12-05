package org.application.service;

import org.application.dto.AccountDto;
import org.application.dto.ChangeAccountPasswordRequest;
import org.application.dto.UpdateAccountRequest;
import org.application.entity.OrganizationMembership;
import org.application.entity.User;
import org.application.repo.UserRepository;
import org.application.security.PasswordPolicy;
import org.application.security.OrganizationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Service
@Transactional(readOnly = true)
public class AccountService {

    private final OrganizationContext context;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;

    public AccountService(
            OrganizationContext context, UserRepository users, PasswordEncoder passwords, JdbcTemplate jdbc) {
        this.context = context;
        this.users = users;
        this.passwords = passwords;
        this.jdbc = jdbc;
    }

    public AccountDto getAccount() {
        OrganizationMembership membership = context.getCurrentMembership();
        return toDto(membership.getUser(), membership);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AccountDto update(UpdateAccountRequest request) {
        User user = lockCurrentUser();
        OrganizationMembership membership = context.getCurrentMembership();
        user.setFirstName(request.firstName().strip());
        user.setLastName(request.lastName().strip());
        return toDto(user, membership);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void changePassword(ChangeAccountPasswordRequest request) {
        User user = lockCurrentUser();
        context.getCurrentMembership();
        if (request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("New passwords must match");
        }

        PasswordPolicy.validate(request.newPassword());
        user.replacePassword(passwords.encode(request.newPassword()));
        jdbc.update("""
                UPDATE password_reset_tokens SET used_at = UTC_TIMESTAMP(6)
                WHERE user_id = ? AND used_at IS NULL
                """, user.getId());
    }

    private User lockCurrentUser() {
        return users.findLockedById(context.getCurrentUserId())
                .orElseThrow(() -> new AccessDeniedException("Account is unavailable"));
    }

    private AccountDto toDto(User user, OrganizationMembership membership) {
        return new AccountDto(user.getFirstName(), user.getLastName(), user.getEmail(),
                membership.getOrganization().getName(), membership.getRole().getName());
    }
}
