package org.application.repo;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.application.entity.Organization;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationRepository extends JpaRepository<Organization, Long> {

    Optional<Organization> findByIdAndActiveTrue(Long id);

    Optional<Organization> findBySlugAndActiveTrue(String slug);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Organization> findLockedByIdAndActiveTrue(Long id);
}
