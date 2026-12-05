package org.application.web.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.application.service.InventoryLabelService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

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
        return "inventory-label";
    }
}
