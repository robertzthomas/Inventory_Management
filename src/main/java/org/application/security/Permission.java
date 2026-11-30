package org.application.security;

public enum Permission {

    // Inventory
    VIEW_INVENTORY,
    RECEIVE_INVENTORY,
    MOVE_INVENTORY,
    SHIP_INVENTORY,
    ADJUST_INVENTORY,

    // Analytics
    VIEW_ANALYTICS,

    // Catalog management
    MANAGE_ITEMS,
    MANAGE_PACKAGING_TYPES,

    // Warehouse management
    MANAGE_WAREHOUSES,
    MANAGE_LOCATIONS,

    // Organization administration
    MANAGE_USERS,
    MANAGE_ORGANIZATION_SETTINGS
}