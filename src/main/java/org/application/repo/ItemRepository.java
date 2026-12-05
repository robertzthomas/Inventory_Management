package org.application.repo;

import jakarta.persistence.LockModeType;

import org.application.entity.Item;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ItemRepository extends JpaRepository<Item, Long> {

    // Inventory catalog

    List<Item> findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
            Long organizationId
    );

    Optional<Item> findByOrganization_IdAndIdAndActiveTrue(
            Long organizationId,
            Long itemId
    );


    // Catalog management

    List<Item> findAllByOrganization_IdOrderByNameAsc(
            Long organizationId
    );

    Optional<Item> findByOrganization_IdAndId(
            Long organizationId,
            Long itemId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Item> findLockedByOrganization_IdAndId(
            Long organizationId,
            Long itemId
    );


    // SKU uniqueness

    boolean existsByOrganization_IdAndSkuIgnoreCase(
            Long organizationId,
            String sku
    );

    boolean existsByOrganization_IdAndSkuIgnoreCaseAndIdNot(
            Long organizationId,
            String sku,
            Long itemId
    );

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Item> findLockedByOrganization_IdAndIdAndActiveTrue(Long organizationId, Long id);
}
