-- Inventory Platform Database
-- MySQL 8.0+
-- Creates the 13 tables in the database blueprint, including primary keys,
-- foreign keys, indexes, and uniqueness constraints.
--
-- IMPORTANT:
-- 1. This script creates a new database named inventory_platform.
-- 2. Run it against a MySQL server account with CREATE DATABASE privileges.
-- 3. This is the initial schema. For the Spring Boot application, put schema
--    changes into versioned Flyway migrations rather than editing production
--    tables manually.
-- 4. Organization ownership is represented by organization_id on tenant-owned
--    tables. Application services must still verify that referenced records
--    (such as items, warehouses, locations, and roles) belong to the same
--    organization. The simple foreign keys below enforce record existence,
--    not every cross-organization ownership rule.

CREATE DATABASE IF NOT EXISTS inventory_platform
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE inventory_platform;

-- ---------------------------------------------------------------------------
-- 1. ORGANIZATIONS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organizations (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    name        VARCHAR(150) NOT NULL,
    slug        VARCHAR(100) NOT NULL,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_organizations PRIMARY KEY (id),
    CONSTRAINT uq_organizations_slug UNIQUE (slug)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 2. USERS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    email          VARCHAR(255) NOT NULL,
    password_hash  VARCHAR(255) NOT NULL,
    first_name     VARCHAR(100) NOT NULL,
    last_name      VARCHAR(100) NOT NULL,
    enabled        BOOLEAN NOT NULL DEFAULT TRUE,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 3. ORGANIZATION ROLES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organization_roles (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    name             VARCHAR(50) NOT NULL,

    CONSTRAINT pk_organization_roles PRIMARY KEY (id),
    CONSTRAINT uq_organization_roles_org_name UNIQUE (organization_id, name),
    CONSTRAINT fk_organization_roles_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_organization_roles_organization_id (organization_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 4. ORGANIZATION MEMBERSHIPS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organization_memberships (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    user_id          BIGINT NOT NULL,
    role_id          BIGINT NOT NULL,
    active           BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_organization_memberships PRIMARY KEY (id),
    CONSTRAINT uq_membership_org_user UNIQUE (organization_id, user_id),
    CONSTRAINT fk_memberships_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_memberships_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_memberships_role
        FOREIGN KEY (role_id) REFERENCES organization_roles (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_memberships_user_id (user_id),
    INDEX idx_memberships_role_id (role_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 5. WAREHOUSES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warehouses (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    name             VARCHAR(150) NOT NULL,
    code             VARCHAR(50) NOT NULL,
    active           BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_warehouses PRIMARY KEY (id),
    CONSTRAINT uq_warehouses_org_code UNIQUE (organization_id, code),
    CONSTRAINT fk_warehouses_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_warehouses_organization_id (organization_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 6. LOCATIONS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS locations (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    warehouse_id   BIGINT NOT NULL,
    name           VARCHAR(150) NOT NULL,
    code           VARCHAR(50) NOT NULL,
    location_type  VARCHAR(30) NOT NULL DEFAULT 'STORAGE',
    active         BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_locations PRIMARY KEY (id),
    CONSTRAINT uq_locations_warehouse_code UNIQUE (warehouse_id, code),
    CONSTRAINT fk_locations_warehouse
        FOREIGN KEY (warehouse_id) REFERENCES warehouses (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_locations_warehouse_id (warehouse_id),
    INDEX idx_locations_type (location_type)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 7. ITEMS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS items (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    name             VARCHAR(150) NOT NULL,
    sku              VARCHAR(100) NOT NULL,
    description      TEXT NULL,
    tracking_method  VARCHAR(20) NOT NULL,
    base_unit        VARCHAR(20) NOT NULL,
    custom_fields    JSON NULL,
    active           BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_items PRIMARY KEY (id),
    CONSTRAINT uq_items_org_sku UNIQUE (organization_id, sku),
    CONSTRAINT fk_items_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_items_organization_id (organization_id),
    INDEX idx_items_name (name),
    INDEX idx_items_tracking_method (tracking_method)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 8. PACKAGING TYPES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS packaging_types (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    name             VARCHAR(100) NOT NULL,
    description      TEXT NULL,
    active           BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_packaging_types PRIMARY KEY (id),
    CONSTRAINT uq_packaging_types_org_name UNIQUE (organization_id, name),
    CONSTRAINT fk_packaging_types_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_packaging_types_organization_id (organization_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 9. INVENTORY UNITS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inventory_units (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    organization_id    BIGINT NOT NULL,
    item_id            BIGINT NOT NULL,
    location_id        BIGINT NOT NULL,
    packaging_type_id  BIGINT NULL,
    unit_code          VARCHAR(100) NOT NULL,
    quantity           DECIMAL(18,4) NOT NULL,
    package_count      INT NOT NULL DEFAULT 1,
    status             VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    custom_fields      JSON NULL,
    created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_inventory_units PRIMARY KEY (id),
    CONSTRAINT uq_inventory_units_unit_code UNIQUE (unit_code),
    CONSTRAINT fk_inventory_units_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_units_item
        FOREIGN KEY (item_id) REFERENCES items (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_units_location
        FOREIGN KEY (location_id) REFERENCES locations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_units_packaging_type
        FOREIGN KEY (packaging_type_id) REFERENCES packaging_types (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_inventory_units_organization_id (organization_id),
    INDEX idx_inventory_units_item_id (item_id),
    INDEX idx_inventory_units_location_id (location_id),
    INDEX idx_inventory_units_status (status)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 10. INVENTORY BALANCES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inventory_balances (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    item_id          BIGINT NOT NULL,
    location_id      BIGINT NOT NULL,
    quantity         DECIMAL(18,4) NOT NULL DEFAULT 0.0000,
    version          BIGINT NOT NULL DEFAULT 0,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                                      ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT pk_inventory_balances PRIMARY KEY (id),
    CONSTRAINT uq_inventory_balance_org_item_location
        UNIQUE (organization_id, item_id, location_id),
    CONSTRAINT fk_inventory_balances_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_balances_item
        FOREIGN KEY (item_id) REFERENCES items (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_balances_location
        FOREIGN KEY (location_id) REFERENCES locations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_inventory_balances_item_id (item_id),
    INDEX idx_inventory_balances_location_id (location_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 11. INVENTORY TRANSACTIONS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inventory_transactions (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    organization_id   BIGINT NOT NULL,
    user_id           BIGINT NULL,
    transaction_type  VARCHAR(30) NOT NULL,
    reference_number  VARCHAR(100) NULL,
    notes             TEXT NULL,
    created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_inventory_transactions PRIMARY KEY (id),
    CONSTRAINT fk_inventory_transactions_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_transactions_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    INDEX idx_inventory_transactions_organization_id (organization_id),
    INDEX idx_inventory_transactions_user_id (user_id),
    INDEX idx_inventory_transactions_type (transaction_type),
    INDEX idx_inventory_transactions_created_at (created_at),
    INDEX idx_inventory_transactions_reference (reference_number)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 12. INVENTORY TRANSACTION LINES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inventory_transaction_lines (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    transaction_id    BIGINT NOT NULL,
    item_id           BIGINT NOT NULL,
    inventory_unit_id BIGINT NULL,
    from_location_id  BIGINT NULL,
    to_location_id    BIGINT NULL,
    quantity          DECIMAL(18,4) NOT NULL,
    unit_of_measure   VARCHAR(20) NOT NULL,

    CONSTRAINT pk_inventory_transaction_lines PRIMARY KEY (id),
    CONSTRAINT fk_transaction_lines_transaction
        FOREIGN KEY (transaction_id) REFERENCES inventory_transactions (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_transaction_lines_item
        FOREIGN KEY (item_id) REFERENCES items (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_transaction_lines_inventory_unit
        FOREIGN KEY (inventory_unit_id) REFERENCES inventory_units (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_transaction_lines_from_location
        FOREIGN KEY (from_location_id) REFERENCES locations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_transaction_lines_to_location
        FOREIGN KEY (to_location_id) REFERENCES locations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_transaction_lines_transaction_id (transaction_id),
    INDEX idx_transaction_lines_item_id (item_id),
    INDEX idx_transaction_lines_inventory_unit_id (inventory_unit_id),
    INDEX idx_transaction_lines_from_location (from_location_id),
    INDEX idx_transaction_lines_to_location (to_location_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 13. CUSTOM FIELD DEFINITIONS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS custom_field_definitions (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    organization_id  BIGINT NOT NULL,
    name             VARCHAR(100) NOT NULL,
    field_key        VARCHAR(100) NOT NULL,
    data_type        VARCHAR(30) NOT NULL,
    scope            VARCHAR(30) NOT NULL,
    required         BOOLEAN NOT NULL DEFAULT FALSE,
    active           BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT pk_custom_field_definitions PRIMARY KEY (id),
    CONSTRAINT uq_custom_field_org_scope_key
        UNIQUE (organization_id, scope, field_key),
    CONSTRAINT fk_custom_fields_organization
        FOREIGN KEY (organization_id) REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_custom_fields_organization_id (organization_id),
    INDEX idx_custom_fields_scope (scope)
) ENGINE=InnoDB;

-- End of initial schema.
-- Verify creation with:
-- SHOW TABLES;
-- SHOW CREATE TABLE inventory_units;
-- SHOW CREATE TABLE inventory_transaction_lines;
