package org.application.security;

import org.application.entity.OrganizationMembership;
import org.application.repo.OrganizationMembershipRepository;
import org.application.repo.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@Transactional(readOnly = true)
public class OrganizationContext {

    private final OrganizationMembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public OrganizationContext(
            OrganizationMembershipRepository membershipRepository,
            UserRepository userRepository) {
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
    }

    public NorthlineUserPrincipal getCurrentUser() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal()
                instanceof NorthlineUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }

        return principal;
    }

    public Long getCurrentUserId() {
        return getCurrentUser().getUserId();
    }

    public OrganizationMembership getCurrentMembership() {
        Long userId = getCurrentUserId();

        boolean enabled = userRepository.findById(userId)
                .map(getCurrentUser()::matchesCredentials)
                .orElse(false);

        if (!enabled) {
            throw new AccessDeniedException("Account is unavailable");
        }

        List<OrganizationMembership> memberships =
                membershipRepository
                        .findAllByUser_IdAndActiveTrueAndOrganization_ActiveTrue(
                                userId
                        );

        if (memberships.isEmpty()) {
            throw new AccessDeniedException(
                    "No active organization membership"
            );
        }

        if (memberships.size() > 1) {
            throw new AccessDeniedException(
                    "Organization selection required"
            );
        }

        OrganizationMembership membership = memberships.getFirst();
        if (!getCurrentUser().matchesMembership(membership)) {
            throw new AccessDeniedException("Organization access changed. Sign in again.");
        }
        return membership;
    }

    public Long getCurrentOrganizationId() {
        return getCurrentMembership().getOrganization().getId();
    }

    public String getCurrentRoleName() {
        return getCurrentMembership().getRole().getName();
    }
}