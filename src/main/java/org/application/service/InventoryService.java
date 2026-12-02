package org.application.service;

import org.application.dto.InventoryUnitDto;
import org.application.entity.InventoryUnit;
import org.application.repo.InventoryUnitRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class InventoryService {

    private final InventoryUnitRepository inventoryUnitRepository;

    public InventoryService(
            InventoryUnitRepository inventoryUnitRepository) {

        this.inventoryUnitRepository = inventoryUnitRepository;
    }

    public List<InventoryUnit> getInventory(
            Long organizationId) {

        return inventoryUnitRepository
                .findAllByOrganization_Id(organizationId);
    }

    public List<InventoryUnit> getWarehouseInventory(
            Long organizationId,
            Long warehouseId) {

        return inventoryUnitRepository
                .findAllByOrganization_IdAndWarehouse_Id(
                        organizationId,
                        warehouseId
                );
    }

    public Optional<InventoryUnit> getByPalletNumber(
            Long organizationId,
            String palletNumber) {

        return inventoryUnitRepository
                .findByOrganization_IdAndPalletNumber(
                        organizationId,
                        palletNumber
                );
    }

    public Optional<InventoryUnit> getByLabelCode(
            Long organizationId,
            String labelCode) {

        return inventoryUnitRepository
                .findByOrganization_IdAndLabelCode(
                        organizationId,
                        labelCode
                );
    }

    public List<InventoryUnitDto> getDashboardInventory(
            Long organizationId) {

        return inventoryUnitRepository
                .findAllByOrganization_Id(organizationId)
                .stream()
                .sorted(Comparator.comparing(
                        InventoryUnit::getCreatedAt).reversed())
                .map(this::toDto)
                .toList();
    }

    private InventoryUnitDto toDto(InventoryUnit unit) {

        return new InventoryUnitDto(
                unit.getPalletNumber(),
                unit.getItem().getName(),
                unit.getNetWeight(),
                unit.getLocation() != null
                        ? unit.getLocation().getName()
                        : "Unassigned",
                unit.getLocation() != null
                        ? unit.getLocation().getCode()
                        : "",
                formatStatus(unit.getStatus()),
                unit.getCreatedAt().toLocalDate().toString(),
                unit.getId(),
                unit.getWarehouse().getId(),
                unit.getLocation() != null
                        ? unit.getLocation().getId()
                        : null,
                unit.getGrossWeight(),
                unit.getTareWeight(),
                unit.getPackageCount(),
                unit.getQuantity()
        );
    }

    private String formatStatus(String status) {
        return switch (status) {
            case "AVAILABLE" -> "In warehouse";
            case "SHIPPED" -> "Shipped";
            case "STAGED" -> "Staged";
            default -> status;
        };
    }
}