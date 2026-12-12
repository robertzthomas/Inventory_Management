package org.application.web.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Pattern;
import org.application.service.InventoryLabelService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.Base64;
import java.util.List;

@Controller
public class InventoryLabelController {

    private final InventoryLabelService labels;

    public InventoryLabelController(InventoryLabelService labels) {
        this.labels = labels;
    }

    @GetMapping("/inventory/labels/{inventoryUnitId}")
    public String printLabel(
            @PathVariable long inventoryUnitId, Model model, HttpServletResponse response) {
        var label = labels.getLabel(inventoryUnitId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory unit not found"));
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("label", label);
        model.addAttribute("labels", List.of(label));
        return "inventory-label";
    }
    @GetMapping("/inventory/receiving/labels")
    public String printReceivingLoad(
            @RequestParam @Pattern(regexp = "(CLO|MLO)-BIN[1-9][0-9]{6}") String loadCode,
            @RequestParam(required = false) Long warehouseId, Model model, HttpServletResponse response) {
        var loadLabels = labels.getReceivingLoadLabels(warehouseId, loadCode);
        if (loadLabels.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No pallets were received for this load");
        }
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("loadCode", loadCode);
        model.addAttribute("labels", loadLabels);
        return "inventory-label";
    }

    @GetMapping("/inventory/scanner-labels/{kind}")
    public String printScannerLabel(@PathVariable String kind, @RequestParam(required = false) Long locationId,
                                    @RequestParam(required = false) String loadId,
                                    Model model, HttpServletResponse response) {
        var label = labels.getScannerLabel(kind, locationId, loadId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Scanner label not found"));
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("label", label);
        model.addAttribute("labels", List.of(label));
        return "inventory-label";
    }

    @GetMapping(value = "/inventory/scanner-labels/{kind}/image", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> scannerImage(@PathVariable String kind,
            @RequestParam(required = false) Long locationId, @RequestParam(required = false) String loadId) {
        return png(labels.getScannerLabel(kind, locationId, loadId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Scanner label not found")));
    }

    @GetMapping(value = "/inventory/labels/{inventoryUnitId}/image", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> inventoryImage(@PathVariable long inventoryUnitId) {
        return png(labels.getLabel(inventoryUnitId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory unit not found")));
    }

    private ResponseEntity<byte[]> png(InventoryLabelService.Label label) {
        String image = label.qrImage();
        byte[] bytes = Base64.getDecoder().decode(image.substring(image.indexOf(',') + 1));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG).body(bytes);
    }
}
