package org.application.service;

import jakarta.persistence.EntityManager;
import org.application.dto.CreateInvitationRequest;
import org.application.dto.InvitationDto;
import org.application.entity.Organization;
import org.application.entity.OrganizationMembership;
import org.application.entity.OrganizationRole;
import org.application.entity.User;
import org.application.repo.OrganizationMembershipRepository;
import org.application.repo.OrganizationRepository;
import org.application.repo.OrganizationRoleRepository;
import org.application.repo.UserRepository;
import org.application.security.EmailLinkToken;
import org.application.security.PasswordPolicy;
import org.application.security.OrganizationContext;
import org.application.security.OrganizationRoleType;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

@Service
public class InvitationService {

    private final JdbcTemplate jdbc;
    private final OrganizationRepository organizations;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRoleRepository roles;
    private final UserRepository users;
    private final OrganizationContext context;
    private final PermissionService permissions;
    private final PasswordEncoder passwords;
    private final EntityManager entityManager;

    public InvitationService(
            JdbcTemplate jdbc, OrganizationRepository organizations,
            OrganizationMembershipRepository memberships, OrganizationRoleRepository roles,
            UserRepository users, OrganizationContext context, PermissionService permissions,
            PasswordEncoder passwords, EntityManager entityManager) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.memberships = memberships;
        this.roles = roles;
        this.users = users;
        this.context = context;
        this.permissions = permissions;
        this.passwords = passwords;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<InvitationDto> list() {
        Long organizationId = requireAdmin();
        return jdbc.query("""
                SELECT id, email, role_name, expires_at,
                       CASE
                         WHEN accepted_at IS NOT NULL THEN 'Accepted'
                         WHEN revoked_at IS NOT NULL THEN 'Revoked'
                         WHEN expires_at <= UTC_TIMESTAMP(6) THEN 'Expired'
                         ELSE 'Pending'
                       END AS status
                FROM organization_invitations
                WHERE organization_id = ?
                ORDER BY id DESC
                """, (row, index) -> new InvitationDto(row.getLong("id"), row.getString("email"),
                row.getString("role_name"), row.getObject("expires_at", LocalDateTime.class)
                .toInstant(ZoneOffset.UTC), row.getString("status")), organizationId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Delivery issue(CreateInvitationRequest request) {
        Organization organization = lockAdminOrganization();
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("An invitation cannot be issued for this email address");
        }

        String token = EmailLinkToken.generate();
        String role = request.role().getDisplayName();
        String tokenHash = EmailLinkToken.hash(token);
        int updated = jdbc.update("""
                UPDATE organization_invitations SET invited_by = ?, role_name = ?,
                    token_hash = ?, expires_at = UTC_TIMESTAMP(6) + INTERVAL 48 HOUR, revoked_at = NULL
                WHERE organization_id = ? AND email = ? AND accepted_at IS NULL
                """, context.getCurrentUserId(), role, tokenHash, organization.getId(), email);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO organization_invitations
                        (organization_id, invited_by, email, role_name, token_hash, expires_at)
                    VALUES (?, ?, ?, ?, ?, UTC_TIMESTAMP(6) + INTERVAL 48 HOUR)
                    """, organization.getId(), context.getCurrentUserId(), email, role, tokenHash);
        }
        return new Delivery(email, organization.getName(), token);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void revoke(Long invitationId) {
        Organization organization = lockAdminOrganization();
        if (jdbc.update("""
                UPDATE organization_invitations SET revoked_at = UTC_TIMESTAMP(6)
                WHERE organization_id = ? AND id = ? AND accepted_at IS NULL AND revoked_at IS NULL
                """, organization.getId(), invitationId) != 1) {
            throw new IllegalArgumentException("Pending invitation not found");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void accept(String token, String firstName, String lastName, String password) {
        if (!EmailLinkToken.isValid(token)) {
            throw invalidInvitation();
        }
        if (firstName == null || firstName.isBlank() || firstName.length() > 100
                || lastName == null || lastName.isBlank() || lastName.length() > 100) {
            throw new IllegalArgumentException("Enter a first and last name of up to 100 characters each");
        }
        PasswordPolicy.validate(password);

        String tokenHash = EmailLinkToken.hash(token);
        Long organizationId = jdbc.query("""
                SELECT organization_id FROM organization_invitations WHERE token_hash = ?
                """, (row, index) -> row.getLong(1), tokenHash)
                .stream().findFirst().orElseThrow(this::invalidInvitation);
        Organization organization = organizations.findLockedByIdAndActiveTrue(organizationId)
                .orElseThrow(this::invalidInvitation);
        Pending pending = jdbc.query("""
                SELECT i.email, i.role_name
                FROM organization_invitations i
                JOIN organization_memberships m
                    ON m.organization_id = i.organization_id AND m.user_id = i.invited_by
                JOIN organization_roles r ON r.id = m.role_id AND r.organization_id = m.organization_id
                JOIN users u ON u.id = i.invited_by
                WHERE i.organization_id = ? AND i.token_hash = ?
                    AND i.accepted_at IS NULL AND i.revoked_at IS NULL
                    AND i.expires_at > UTC_TIMESTAMP(6)
                    AND m.active = TRUE AND u.enabled = TRUE AND r.name = ?
                """, (row, index) -> new Pending(row.getString("email"), row.getString("role_name")),
                organizationId, tokenHash, OrganizationRoleType.ADMIN.getDisplayName())
                .stream().findFirst().orElseThrow(this::invalidInvitation);

        if (users.existsByEmailIgnoreCase(pending.email())) {
            throw invalidInvitation();
        }
        OrganizationRole role = roles.findByOrganization_IdAndName(organizationId, pending.role())
                .orElseGet(() -> roles.save(new OrganizationRole(organization, pending.role())));
        if (!pending.role().equals(role.getName())) {
            throw invalidInvitation();
        }
        User user = users.saveAndFlush(new User(pending.email(), passwords.encode(password),
                firstName.strip(), lastName.strip()));
        memberships.saveAndFlush(new OrganizationMembership(organization, user, role));
        if (jdbc.update("""
                UPDATE organization_invitations SET accepted_at = UTC_TIMESTAMP(6)
                WHERE organization_id = ? AND token_hash = ? AND expires_at > UTC_TIMESTAMP(6)
                    AND accepted_at IS NULL AND revoked_at IS NULL
                """, organizationId, tokenHash) != 1) {
            throw invalidInvitation();
        }
    }

    private Organization lockAdminOrganization() {
        Long organizationId = requireAdmin();
        organizations.findLockedByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new AccessDeniedException("Organization is unavailable"));
        entityManager.clear();
        if (!organizationId.equals(requireAdmin())) {
            throw new AccessDeniedException("Organization membership changed");
        }
        return entityManager.getReference(Organization.class, organizationId);
    }

    private Long requireAdmin() {
        permissions.requirePermission(Permission.MANAGE_USERS);
        return context.getCurrentOrganizationId();
    }

    private IllegalArgumentException invalidInvitation() {
        return new IllegalArgumentException("This invitation is unavailable. Ask your administrator for a new link.");
    }

    private record Pending(String email, String role) {
    }

    public record Delivery(String email, String organizationName, String token) {
        @Override
        public String toString() {
            return "Invitation email delivery";
        }
    }
}
