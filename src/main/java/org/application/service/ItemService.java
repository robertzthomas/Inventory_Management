package org.application.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.CreateItemRequest;
import org.application.dto.UpdateItemRequest;
import org.application.dto.ItemDto;

import org.application.entity.Item;
import org.application.entity.Organization;

import org.application.repo.ItemRepository;
import org.application.repo.OrganizationRepository;
import org.application.repo.InventoryUnitRepository;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.Locale;

@Service
@Validated
@Transactional(readOnly = true)
public class ItemService {

    private final ItemRepository itemRepository;
    private final OrganizationRepository organizationRepository;
    private final InventoryUnitRepository inventoryUnitRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    private final EntityManager entityManager;

    public ItemService(
            ItemRepository itemRepository,
            OrganizationRepository organizationRepository,
            InventoryUnitRepository inventoryUnitRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService,
            EntityManager entityManager) {

        this.itemRepository = itemRepository;
        this.organizationRepository = organizationRepository;
        this.inventoryUnitRepository = inventoryUnitRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.entityManager = entityManager;
    }


    // Inventory catalog

    public List<Item> getActiveItems(Long organizationId) {

        return itemRepository
                .findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
                        organizationId
                );
    }

    public List<String> getActiveItemNames(Long organizationId) {

        return getActiveItems(organizationId)
                .stream()
                .map(Item::getName)
                .toList();
    }


    // Catalog management

    public List<ItemDto> getItems() {

        permissionService.requirePermission(
                Permission.MANAGE_ITEMS
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        return itemRepository
                .findAllByOrganization_IdOrderByNameAsc(
                        organizationId
                )
                .stream()
                .map(this::toDto)
                .toList();
    }

    public ItemDto getItem(Long itemId) {

        permissionService.requirePermission(
                Permission.MANAGE_ITEMS
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Item item = itemRepository
                .findByOrganization_IdAndId(
                        organizationId,
                        itemId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Product not found"
                ));

        return toDto(item);
    }


    // Create product

    @Transactional
    public ItemDto createItem(
            @NotNull @Valid CreateItemRequest request) {

        permissionService.requirePermission(
                Permission.MANAGE_ITEMS
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Organization organization = organizationRepository
                .findByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Active organization not found"
                ));

        String sku = normalizeSku(request.sku());

        if (itemRepository
                .existsByOrganization_IdAndSkuIgnoreCase(
                        organizationId,
                        sku
                )) {

            throw new IllegalArgumentException(
                    "A product with this SKU already exists"
            );
        }

        Item item = new Item(
                organization,
                sku,
                request.name().strip()
        );

        item.setDescription(
                normalizeOptionalText(request.description())
        );

        item.setUnitOfMeasure(
                normalizeUnitOfMeasure(request.unitOfMeasure())
        );

        item.setActive(true);

        return saveAndReturn(item);
    }


    // Update product

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ItemDto updateItem(
            Long itemId,
            @NotNull @Valid UpdateItemRequest request) {

        permissionService.requirePermission(
                Permission.MANAGE_ITEMS
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Item item = findLockedItem(
                organizationId,
                itemId
        );

        String sku = normalizeSku(request.sku());

        String unitOfMeasure = normalizeUnitOfMeasure(
                request.unitOfMeasure()
        );

        if (itemRepository
                .existsByOrganization_IdAndSkuIgnoreCaseAndIdNot(
                        organizationId,
                        sku,
                        itemId
                )) {

            throw new IllegalArgumentException(
                    "A product with this SKU already exists"
            );
        }

        boolean unitOfMeasureChanged =
                !item.getUnitOfMeasure()
                        .equalsIgnoreCase(unitOfMeasure);

        if (unitOfMeasureChanged
                && inventoryUnitRepository
                .existsByOrganization_IdAndItem_Id(
                        organizationId,
                        itemId
                )) {

            throw new IllegalArgumentException(
                    "Unit of measure cannot be changed "
                            + "after inventory has been associated "
                            + "with this product"
            );
        }

        item.setSku(sku);

        item.setName(
                request.name().strip()
        );

        item.setDescription(
                normalizeOptionalText(request.description())
        );

        item.setUnitOfMeasure(unitOfMeasure);

        return saveAndReturn(item);
    }


    // Product activation and deactivation

    @Transactional
    public ItemDto deactivateItem(Long itemId) {

        return updateActiveStatus(
                itemId,
                false
        );
    }

    @Transactional
    public ItemDto activateItem(Long itemId) {

        return updateActiveStatus(
                itemId,
                true
        );
    }

    private ItemDto updateActiveStatus(
            Long itemId,
            boolean active) {

        permissionService.requirePermission(
                Permission.MANAGE_ITEMS
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Item item = findLockedItem(
                organizationId,
                itemId
        );

        if (item.isActive() == active) {
            return toDto(item);
        }

        item.setActive(active);

        return saveAndReturn(item);
    }


    // Persistence helpers

    private Item findLockedItem(
            Long organizationId,
            Long itemId) {

        return itemRepository
                .findLockedByOrganization_IdAndId(
                        organizationId,
                        itemId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Product not found"
                ));
    }

    private ItemDto saveAndReturn(Item item) {

        Item savedItem = itemRepository.saveAndFlush(item);

        entityManager.refresh(savedItem);

        return toDto(savedItem);
    }


    // Normalization helpers

    private String normalizeSku(String sku) {

        return sku.strip()
                .toUpperCase(Locale.ROOT);
    }

    private String normalizeUnitOfMeasure(
            String unitOfMeasure) {

        return unitOfMeasure.strip()
                .toUpperCase(Locale.ROOT);
    }

    private String normalizeOptionalText(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.strip();
    }


    // DTO mapping

    private ItemDto toDto(Item item) {

        return new ItemDto(
                item.getId(),

                item.getSku(),
                item.getName(),
                item.getDescription(),
                item.getUnitOfMeasure(),

                item.isActive(),

                item.getCreatedAt(),
                item.getUpdatedAt()
        );
    }
}