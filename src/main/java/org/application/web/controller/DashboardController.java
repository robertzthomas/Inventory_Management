package org.application.web.controller;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.application.service.AccountService;
import org.application.service.OverviewHeaderService;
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

    private final AccountService accounts;
    private final OverviewHeaderService headers;
    private final InventoryCatalogService inventoryCatalogService;
    private final ItemService itemService;
    private final LocationService locationService;
    private final WarehouseService warehouseService;
    private final OrganizationService organizationService;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public DashboardController(
            AccountService accounts,
            OverviewHeaderService headers,
            InventoryCatalogService inventoryCatalogService,
            ItemService itemService,
            LocationService locationService,
            WarehouseService warehouseService,
            OrganizationService organizationService,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.accounts = accounts;
        this.headers = headers;
        this.inventoryCatalogService = inventoryCatalogService;
        this.itemService = itemService;
        this.locationService = locationService;
        this.warehouseService = warehouseService;
        this.organizationService = organizationService;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    @GetMapping("/help")
    public String help() {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        return "user-guide";
    }

    @GetMapping("/")
    public String dashboard(Model model) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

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

        var account = accounts.getAccount();
        model.addAttribute("currentUserId", organizationContext.getCurrentUserId());
        model.addAttribute("currentUserFirstName", account.firstName());
        model.addAttribute("currentUserLastName", account.lastName());
        model.addAttribute("currentUserEmail", account.signIn());
        model.addAttribute("currentRole", account.role());

        // User permissions

        model.addAttribute("overviewHeader", headers.getHeader());
        var permissions = permissionService.getCurrentPermissions();
        model.addAttribute("permissions", permissions);
        model.addAttribute("canAdminister", permissions.contains(Permission.MANAGE_ORGANIZATION_SETTINGS));

        return "index";
    }
}