package org.application.repo;

import org.application.entity.OrganizationRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrganizationRoleRepository extends JpaRepository<OrganizationRole, Long> {

    Optional<OrganizationRole> findByOrganization_IdAndName(Long organizationId, String name);
}
