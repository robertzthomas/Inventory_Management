
-- ============================================================
-- V4: Inventory Units and Balances
-- ============================================================

-- ------------------------------------------------------------
-- Inventory Units
-- Individual pallets or other tracked inventory units.
-- ------------------------------------------------------------

CREATE TABLE inventory_units (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT,
    item_id BIGINT NOT NULL,
    packaging_type_id BIGINT NOT NULL,

    pallet_number VARCHAR(100) NOT NULL,
    label_code VARCHAR(150) NOT NULL,

    gross_weight DECIMAL(12,3) NOT NULL DEFAULT 0,
    tare_weight DECIMAL(12,3) NOT NULL DEFAULT 0,
    net_weight DECIMAL(12,3)
        GENERATED ALWAYS AS (gross_weight - tare_weight) STORED,

    package_count INT NOT NULL DEFAULT 1,
    quantity DECIMAL(12,3) NOT NULL DEFAULT 1,

    status VARCHAR(30) NOT NULL DEFAULT 'AVAILABLE',

    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_inventory_units PRIMARY KEY (id),

    CONSTRAINT uq_inventory_units_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT uq_inventory_units_pallet
        UNIQUE (organization_id, pallet_number),

    CONSTRAINT uq_inventory_units_label
        UNIQUE (organization_id, label_code),

    CONSTRAINT chk_inventory_units_gross_weight
        CHECK (gross_weight >= 0),

    CONSTRAINT chk_inventory_units_tare_weight
        CHECK (tare_weight >= 0),

    CONSTRAINT chk_inventory_units_net_weight
        CHECK (gross_weight >= tare_weight),

    CONSTRAINT chk_inventory_units_package_count
        CHECK (package_count > 0),

    CONSTRAINT chk_inventory_units_quantity
        CHECK (quantity >= 0),

    CONSTRAINT fk_inventory_units_warehouse
        FOREIGN KEY (organization_id, warehouse_id)
        REFERENCES warehouses (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_units_location
        FOREIGN KEY (organization_id, location_id)
        REFERENCES locations (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_units_item
        FOREIGN KEY (organization_id, item_id)
        REFERENCES items (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_units_packaging
        FOREIGN KEY (organization_id, packaging_type_id)
        REFERENCES packaging_types (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;


-- ------------------------------------------------------------
-- Inventory Balances
-- Current aggregate inventory quantities and weights.
-- One balance record per organization, warehouse, item,
-- and location.
-- ------------------------------------------------------------

CREATE TABLE inventory_balances (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT,
    item_id BIGINT NOT NULL,

    total_quantity DECIMAL(14,3) NOT NULL DEFAULT 0,
    total_weight DECIMAL(14,3) NOT NULL DEFAULT 0,
    pallet_count INT NOT NULL DEFAULT 0,

    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_inventory_balances PRIMARY KEY (id),

    CONSTRAINT uq_inventory_balances_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT fk_inventory_balances_warehouse
        FOREIGN KEY (organization_id, warehouse_id)
        REFERENCES warehouses (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_balances_location
        FOREIGN KEY (organization_id, location_id)
        REFERENCES locations (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_balances_item
        FOREIGN KEY (organization_id, item_id)
        REFERENCES items (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT chk_inventory_balances_quantity
        CHECK (total_quantity >= 0),

    CONSTRAINT chk_inventory_balances_weight
        CHECK (total_weight >= 0),

    CONSTRAINT chk_inventory_balances_pallet_count
        CHECK (pallet_count >= 0)
) ENGINE=InnoDB;

CREATE INDEX idx_inventory_balances_lookup
    ON inventory_balances
        (organization_id, warehouse_id, item_id, location_id);
