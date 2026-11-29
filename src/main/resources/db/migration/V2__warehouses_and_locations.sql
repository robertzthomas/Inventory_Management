
-- ============================================================
-- V2: Warehouses and Locations
-- ============================================================

-- ------------------------------------------------------------
-- Warehouses
-- Each organization can operate multiple warehouses.
-- ------------------------------------------------------------

CREATE TABLE warehouses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    code VARCHAR(50) NOT NULL,
    address_line_1 VARCHAR(255),
    address_line_2 VARCHAR(255),
    city VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(20),
    country VARCHAR(100) NOT NULL DEFAULT 'USA',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_warehouses PRIMARY KEY (id),
    CONSTRAINT uq_warehouses_org_code UNIQUE (organization_id, code),
    CONSTRAINT uq_warehouses_org_id UNIQUE (organization_id, id),

    CONSTRAINT fk_warehouses_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;


-- ------------------------------------------------------------
-- Locations
-- Physical storage locations within a warehouse.
-- Examples: A-01, B-02, Receiving, Shipping, Staging.
-- ------------------------------------------------------------

CREATE TABLE locations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    parent_location_id BIGINT,
    name VARCHAR(100) NOT NULL,
    code VARCHAR(50) NOT NULL,
    location_type VARCHAR(30) NOT NULL DEFAULT 'STORAGE',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_locations PRIMARY KEY (id),
    CONSTRAINT uq_locations_warehouse_code UNIQUE (warehouse_id, code),
    CONSTRAINT uq_locations_org_id UNIQUE (organization_id, id),

    CONSTRAINT fk_locations_warehouse
        FOREIGN KEY (organization_id, warehouse_id)
        REFERENCES warehouses (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_locations_parent
        FOREIGN KEY (organization_id, parent_location_id)
        REFERENCES locations (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE INDEX idx_locations_warehouse
    ON locations (organization_id, warehouse_id);

CREATE INDEX idx_locations_parent
    ON locations (organization_id, parent_location_id);
