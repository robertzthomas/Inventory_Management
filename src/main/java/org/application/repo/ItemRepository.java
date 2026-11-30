package org.application.repo;

import org.application.entity.Item;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ItemRepository extends JpaRepository<Item, Long> {

    List<Item> findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
            Long organizationId
    );

    Optional<Item> findByOrganization_IdAndIdAndActiveTrue(
            Long organizationId,
            Long itemId
    );

    boolean existsByOrganization_IdAndSkuIgnoreCase(
            Long organizationId,
            String sku
    );
}