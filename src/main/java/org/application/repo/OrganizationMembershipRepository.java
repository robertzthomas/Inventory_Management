package org.application.repo;

import org.application.entity.OrganizationMembership;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrganizationMembershipRepository
        extends JpaRepository<OrganizationMembership, Long> {

    @EntityGraph(attributePaths = {"organization", "role"})
    List<OrganizationMembership>
    findAllByUser_IdAndActiveTrueAndOrganization_ActiveTrue(
            Long userId
    );

    @EntityGraph(attributePaths = {"organization", "role"})
    Optional<OrganizationMembership>
    findByUser_IdAndOrganization_IdAndActiveTrueAndOrganization_ActiveTrue(
            Long userId,
            Long organizationId
    );

    @EntityGraph(attributePaths = {"user", "role"})
    List<OrganizationMembership> findAllByOrganization_IdOrderByUser_EmailAsc(
            Long organizationId);

    @EntityGraph(attributePaths = {"user", "role"})
    Optional<OrganizationMembership> findByOrganization_IdAndUser_Id(
            Long organizationId, Long userId);

    boolean existsByUser_IdAndOrganization_IdNotAndActiveTrue(
            Long userId, Long organizationId);
}
