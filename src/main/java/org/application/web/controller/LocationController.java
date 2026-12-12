package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.CreateLocationRequest;
import org.application.dto.UpdateLocationRequest;
import org.application.dto.LocationDto;
import org.application.service.LocationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/locations")
public class LocationController {

    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping
    public List<LocationDto> getLocations(@RequestParam(required = false) Long warehouseId) {
        return locationService.getLocations(warehouseId);
    }

    @GetMapping("/{locationId}")
    public LocationDto getLocation(@PathVariable Long locationId) {
        return locationService.getLocation(locationId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LocationDto createLocation(@Valid @RequestBody CreateLocationRequest request) {
        return locationService.createLocation(request);
    }

    @PutMapping("/{locationId}")
    public LocationDto updateLocation(
            @PathVariable Long locationId,
            @Valid @RequestBody UpdateLocationRequest request) {
        return locationService.updateLocation(locationId, request);
    }

    @PatchMapping("/{locationId}/activate")
    public LocationDto activateLocation(@PathVariable Long locationId) {
        return locationService.activateLocation(locationId);
    }

    @PatchMapping("/{locationId}/deactivate")
    public LocationDto deactivateLocation(@PathVariable Long locationId) {
        return locationService.deactivateLocation(locationId);
    }
}
