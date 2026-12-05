package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.CreateItemRequest;
import org.application.dto.UpdateItemRequest;
import org.application.dto.ItemDto;

import org.application.service.ItemService;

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
@RequestMapping("/api/items")
public class ItemController {

    private final ItemService itemService;

    public ItemController(ItemService itemService) {

        this.itemService = itemService;
    }


    // Retrieve products

    @GetMapping
    public ResponseEntity<List<ItemDto>> getItems() {

        return ResponseEntity.ok(
                itemService.getItems()
        );
    }

    @GetMapping("/{itemId}")
    public ResponseEntity<ItemDto> getItem(
            @PathVariable("itemId") Long itemId) {

        return ResponseEntity.ok(
                itemService.getItem(itemId)
        );
    }


    // Create product

    @PostMapping
    public ResponseEntity<ItemDto> createItem(
            @Valid @RequestBody CreateItemRequest request) {

        ItemDto item = itemService.createItem(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(item);
    }


    // Update product

    @PutMapping("/{itemId}")
    public ResponseEntity<ItemDto> updateItem(
            @PathVariable("itemId") Long itemId,
            @Valid @RequestBody UpdateItemRequest request) {

        return ResponseEntity.ok(
                itemService.updateItem(
                        itemId,
                        request
                )
        );
    }


    // Product activation and deactivation

    @PatchMapping("/{itemId}/deactivate")
    public ResponseEntity<ItemDto> deactivateItem(
            @PathVariable("itemId") Long itemId) {

        return ResponseEntity.ok(
                itemService.deactivateItem(itemId)
        );
    }

    @PatchMapping("/{itemId}/activate")
    public ResponseEntity<ItemDto> activateItem(
            @PathVariable("itemId") Long itemId) {

        return ResponseEntity.ok(
                itemService.activateItem(itemId)
        );
    }
}