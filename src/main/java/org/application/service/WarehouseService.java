package org.application.service;

import org.application.entity.Warehouse;
import org.application.repo.WarehouseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;

    public WarehouseService(WarehouseRepository warehouseRepository) {
        this.warehouseRepository = warehouseRepository;
    }

    public List<Warehouse> getActiveWarehouses(Long organizationId) {
        return warehouseRepository
                .findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
                        organizationId);
    }

    public Optional<Warehouse> getActiveWarehouse(
            Long organizationId,
            Long warehouseId) {
        return warehouseRepository
                .findByOrganization_IdAndIdAndActiveTrue(
                        organizationId, warehouseId);
    }
}