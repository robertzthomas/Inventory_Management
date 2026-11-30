package org.application.service;

import org.application.entity.Location;
import org.application.repo.LocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class LocationService {

    private final LocationRepository locationRepository;

    public LocationService(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    public List<Location> getActiveLocations(Long organizationId) {
        return locationRepository
                .findAllByOrganization_IdAndActiveTrueOrderByCodeAsc(
                        organizationId);
    }

    public List<Location> getActiveWarehouseLocations(
            Long organizationId,
            Long warehouseId) {
        return locationRepository
                .findAllByOrganization_IdAndWarehouse_IdAndActiveTrueOrderByCodeAsc(
                        organizationId, warehouseId);
    }

    public List<String> getActiveLocationNames(Long organizationId) {
        return getActiveLocations(organizationId)
                .stream()
                .map(Location::getName)
                .toList();
    }
}