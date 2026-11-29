
-- ============================================================
-- V5: Inventory Transactions
-- ============================================================

-- ------------------------------------------------------------
-- Inventory Transactions
-- Records every inventory operation.
-- Examples: RECEIVE, MOVE, SHIP, ADJUST.
-- ------------------------------------------------------------

CREATE TABLE inventory_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,

    transaction_type VARCHAR(30) NOT NULL,
    reference_number VARCHAR(100),
    notes TEXT,

    performed_by BIGINT,
    transaction_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_inventory_transactions PRIMARY KEY (id),

    CONSTRAINT uq_inventory_transactions_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT fk_inventory_transactions_warehouse
        FOREIGN KEY (organization_id, warehouse_id)
        REFERENCES warehouses (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_transactions_user
        FOREIGN KEY (performed_by)
        REFERENCES users (id)
        ON UPDATE CASCADE ON DELETE SET NULL
) ENGINE=InnoDB;

CREATE INDEX idx_inventory_transactions_date
    ON inventory_transactions (organization_id, transaction_date);

CREATE INDEX idx_inventory_transactions_type
    ON inventory_transactions (organization_id, transaction_type);


-- ------------------------------------------------------------
-- Inventory Transaction Lines
-- Individual inventory units affected by a transaction.
-- ------------------------------------------------------------

CREATE TABLE inventory_transaction_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    transaction_id BIGINT NOT NULL,
    inventory_unit_id BIGINT NOT NULL,

    from_location_id BIGINT,
    to_location_id BIGINT,

    quantity DECIMAL(12,3) NOT NULL DEFAULT 1,
    weight DECIMAL(12,3) NOT NULL DEFAULT 0,

    notes VARCHAR(500),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_inventory_transaction_lines PRIMARY KEY (id),

    CONSTRAINT uq_inventory_transaction_lines_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT fk_transaction_lines_transaction
        FOREIGN KEY (organization_id, transaction_id)
        REFERENCES inventory_transactions (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_transaction_lines_inventory_unit
        FOREIGN KEY (organization_id, inventory_unit_id)
        REFERENCES inventory_units (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_transaction_lines_from_location
        FOREIGN KEY (organization_id, from_location_id)
        REFERENCES locations (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_transaction_lines_to_location
        FOREIGN KEY (organization_id, to_location_id)
        REFERENCES locations (organization_id, id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT chk_transaction_lines_quantity
        CHECK (quantity >= 0),

    CONSTRAINT chk_transaction_lines_weight
        CHECK (weight >= 0)
) ENGINE=InnoDB;

CREATE INDEX idx_transaction_lines_transaction
    ON inventory_transaction_lines (organization_id, transaction_id);

CREATE INDEX idx_transaction_lines_inventory_unit
    ON inventory_transaction_lines (organization_id, inventory_unit_id);
