package org.application.web.controller;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.application.service.InventoryService;
import org.application.service.InventoryCatalogService;
import org.application.service.ItemService;
import org.application.service.LocationService;
import org.application.service.WarehouseService;
import org.application.service.OrganizationService;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DashboardController {

    private final InventoryService inventoryService;
    private final InventoryCatalogService inventoryCatalogService;
    private final ItemService itemService;
    private final LocationService locationService;
    private final WarehouseService warehouseService;
    private final OrganizationService organizationService;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public DashboardController(
            InventoryService inventoryService,
            InventoryCatalogService inventoryCatalogService,
            ItemService itemService,
            LocationService locationService,
            WarehouseService warehouseService,
            OrganizationService organizationService,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.inventoryService = inventoryService;
        this.inventoryCatalogService = inventoryCatalogService;
        this.itemService = itemService;
        this.locationService = locationService;
        this.warehouseService = warehouseService;
        this.organizationService = organizationService;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    @GetMapping("/")
    public String dashboard(Model model) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        // Inventory data

        model.addAttribute(
                "pallets",
                inventoryService.getDashboardInventory(organizationId)
        );

        // Existing dashboard catalog data

        model.addAttribute(
                "products",
                itemService.getActiveItemNames(organizationId)
        );

        model.addAttribute(
                "locations",
                locationService.getActiveLocationNames(organizationId)
        );

        // Structured inventory catalog

        model.addAttribute(
                "inventoryCatalog",
                inventoryCatalogService.getInventoryCatalog()
        );

        // Organization information

        model.addAttribute(
                "organization",
                organizationService.getActiveOrganization(organizationId)
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Active organization not found"
                                )
                        )
        );

        model.addAttribute(
                "warehouses",
                warehouseService.getActiveWarehouses(organizationId)
        );

        // Authenticated user information

        model.addAttribute(
                "currentUserFirstName",
                organizationContext.getCurrentUser().getFirstName()
        );

        model.addAttribute(
                "currentUserLastName",
                organizationContext.getCurrentUser().getLastName()
        );

        model.addAttribute(
                "currentUserEmail",
                organizationContext.getCurrentUser().getEmail()
        );

        model.addAttribute(
                "currentRole",
                organizationContext.getCurrentRoleName()
        );

        // User permissions

        model.addAttribute(
                "permissions",
                permissionService.getCurrentPermissions()
        );

        return "index";
    }
}