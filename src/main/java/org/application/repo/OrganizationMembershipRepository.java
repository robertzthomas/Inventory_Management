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
}