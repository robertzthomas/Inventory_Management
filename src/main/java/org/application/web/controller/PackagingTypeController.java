package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.CreatePackagingTypeRequest;
import org.application.dto.UpdatePackagingTypeRequest;
import org.application.dto.PackagingTypeDto;

import org.application.service.PackagingTypeService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/packaging-types")
public class PackagingTypeController {

    private final PackagingTypeService packagingTypeService;

    public PackagingTypeController(
            PackagingTypeService packagingTypeService) {

        this.packagingTypeService = packagingTypeService;
    }


    // Retrieve packaging types

    @GetMapping
    public ResponseEntity<List<PackagingTypeDto>>
    getPackagingTypes() {

        return ResponseEntity.ok(
                packagingTypeService.getPackagingTypes()
        );
    }

    @GetMapping("/{packagingTypeId}")
    public ResponseEntity<PackagingTypeDto> getPackagingType(
            @PathVariable("packagingTypeId")
            Long packagingTypeId) {

        return ResponseEntity.ok(
                packagingTypeService.getPackagingType(
                        packagingTypeId
                )
        );
    }


    // Create packaging type

    @PostMapping
    public ResponseEntity<PackagingTypeDto> createPackagingType(
            @Valid @RequestBody
            CreatePackagingTypeRequest request) {

        PackagingTypeDto packagingType =
                packagingTypeService.createPackagingType(
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(packagingType);
    }


    // Update packaging type

    @PutMapping("/{packagingTypeId}")
    public ResponseEntity<PackagingTypeDto> updatePackagingType(
            @PathVariable("packagingTypeId")
            Long packagingTypeId,

            @Valid @RequestBody
            UpdatePackagingTypeRequest request) {

        return ResponseEntity.ok(
                packagingTypeService.updatePackagingType(
                        packagingTypeId,
                        request
                )
        );
    }


    // Packaging type activation and deactivation

    @PatchMapping("/{packagingTypeId}/deactivate")
    public ResponseEntity<PackagingTypeDto>
    deactivatePackagingType(
            @PathVariable("packagingTypeId")
            Long packagingTypeId) {

        return ResponseEntity.ok(
                packagingTypeService.deactivatePackagingType(
                        packagingTypeId
                )
        );
    }

    @PatchMapping("/{packagingTypeId}/activate")
    public ResponseEntity<PackagingTypeDto>
    activatePackagingType(
            @PathVariable("packagingTypeId")
            Long packagingTypeId) {

        return ResponseEntity.ok(
                packagingTypeService.activatePackagingType(
                        packagingTypeId
                )
        );
    }
}