package org.application.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.application.dto.OrganizationUserDto;
import org.application.dto.UpdateOrganizationUserRoleRequest;
import org.application.entity.Organization;
import org.application.entity.OrganizationMembership;
import org.application.entity.OrganizationRole;
import org.application.entity.User;
import org.application.repo.OrganizationMembershipRepository;
import org.application.repo.OrganizationRepository;
import org.application.repo.OrganizationRoleRepository;
import org.application.repo.UserRepository;
import org.application.security.OrganizationContext;
import org.application.security.OrganizationRoleType;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Service
@Validated
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationRoleRepository roleRepository;
    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;
    private final EntityManager entityManager;

    public UserService(
            UserRepository userRepository,
            OrganizationMembershipRepository membershipRepository,
            OrganizationRepository organizationRepository,
            OrganizationRoleRepository roleRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService,
            EntityManager entityManager) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.organizationRepository = organizationRepository;
        this.roleRepository = roleRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.entityManager = entityManager;
    }

    public List<OrganizationUserDto> getUsers() {
        return membershipRepository.findAllByOrganization_IdOrderByUser_EmailAsc(
                        requireUserManagement())
                .stream()
                .map(this::toDto)
                .toList();
    }

    public OrganizationUserDto getUser(Long userId) {
        return toDto(findMembership(requireUserManagement(), userId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrganizationUserDto updateRole(
            Long userId, @NotNull @Valid UpdateOrganizationUserRoleRequest request) {
        Organization organization = lockOrganizationForWrite(userId);
        OrganizationMembership membership = findMembership(organization.getId(), userId);
        requireNotRemoved(membership);
        String previousRole = membership.getRole().getName();
        String newRole = request.role().getDisplayName();
        if (previousRole.equals(newRole)) {
            return toDto(membership);
        }
        OrganizationRole role = roleRepository.findByOrganization_IdAndName(
                        organization.getId(), newRole)
                .orElseGet(() -> roleRepository.save(new OrganizationRole(organization, newRole)));
        if (!newRole.equals(role.getName())) {
            throw new IllegalArgumentException("The organization role name requires correction");
        }
        membership.setRole(role);
        recordChange(membership, previousRole, membership.isActive(), "ROLE");
        return toDto(membership);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrganizationUserDto setMembershipActive(Long userId, boolean active) {
        Organization organization = lockOrganizationForWrite(userId);
        OrganizationMembership membership = findMembership(organization.getId(), userId);
        requireNotRemoved(membership);
        if (membership.isActive() == active) {
            return toDto(membership);
        }

        if (active) {
            User user = userRepository.findLockedById(userId)
                    .orElseThrow(() -> new IllegalArgumentException("User account is unavailable"));
            entityManager.refresh(user);
            if (!user.isEnabled() || membershipRepository.existsByUser_IdAndOrganization_IdNotAndActiveTrue(
                    userId, organization.getId())) {
                throw new IllegalArgumentException("This account is unavailable for activation");
            }
            if (OrganizationRoleType.fromDisplayName(membership.getRole().getName()).isEmpty()) {
                throw new IllegalArgumentException("Assign a supported role before activating this membership");
            }
        }

        membership.setActive(active);
        recordChange(membership, membership.getRole().getName(), !active, active ? "ACTIVATE" : "DEACTIVATE");
        return toDto(membership);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrganizationUserDto removeMembership(Long userId) {
        Organization organization = lockOrganizationForWrite(userId);
        OrganizationMembership membership = findMembership(organization.getId(), userId);
        if (membership.getRemovedAt() == null) {
            boolean previousActive = membership.isActive();
            membership.remove();
            recordChange(membership, membership.getRole().getName(), previousActive, "REMOVE");
        }
        return toDto(membership);
    }

    private void requireNotRemoved(OrganizationMembership membership) {
        if (membership.getRemovedAt() != null) {
            throw new IllegalArgumentException("This user was removed from the organization");
        }
    }

    private Long requireUserManagement() {
        permissionService.requirePermission(Permission.MANAGE_USERS);
        return organizationContext.getCurrentOrganizationId();
    }

    private Organization lockOrganizationForWrite(Long targetUserId) {
        Long organizationId = requireUserManagement();
        organizationRepository.findLockedByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new AccessDeniedException("Organization is unavailable"));

        // Read the acting membership again after waiting for any earlier admin write.
        // Clearing the persistence context keeps the transaction's database lock held.
        entityManager.clear();
        if (!organizationId.equals(requireUserManagement())) {
            throw new AccessDeniedException("Organization membership changed");
        }
        // The acting administrator must remain active and retain their own role.
        if (organizationContext.getCurrentUserId().equals(targetUserId)) {
            throw new IllegalArgumentException("You cannot change your own role or membership status");
        }
        return entityManager.getReference(Organization.class, organizationId);
    }

    private OrganizationMembership findMembership(Long organizationId, Long userId) {
        return membershipRepository.findByOrganization_IdAndUser_Id(organizationId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Organization user not found"));
    }

    private void recordChange(
            OrganizationMembership membership, String previousRole, boolean previousActive, String changeType) {
        membership.revokeExistingSessions();
        entityManager.flush();
        entityManager.createNativeQuery("""
                INSERT INTO organization_membership_audit (
                    organization_id, membership_id, actor_user_id, previous_role,
                    new_role, previous_active, new_active, change_type
                ) VALUES (:organizationId, :membershipId, :actorId, :previousRole,
                          :newRole, :previousActive, :newActive, :changeType)
                """)
                .setParameter("organizationId", membership.getOrganization().getId())
                .setParameter("membershipId", membership.getId())
                .setParameter("actorId", organizationContext.getCurrentUserId())
                .setParameter("previousRole", previousRole)
                .setParameter("newRole", membership.getRole().getName())
                .setParameter("previousActive", previousActive)
                .setParameter("newActive", membership.isActive())
                .setParameter("changeType", changeType)
                .executeUpdate();
    }

    private OrganizationUserDto toDto(OrganizationMembership membership) {
        User user = membership.getUser();
        return new OrganizationUserDto(user.getId(), user.getEmail(), user.getFirstName(),
                user.getLastName(), membership.getRole().getName(), membership.isActive(),
                user.isEnabled(), membership.getCreatedAt(), membership.getRemovedAt());
    }
}
