CREATE TABLE inventory_adjustments (

    id BIGINT NOT NULL AUTO_INCREMENT,

    organization_id BIGINT NOT NULL,
    transaction_line_id BIGINT NOT NULL,

    previous_gross_weight DECIMAL(12,3) NOT NULL,
    new_gross_weight DECIMAL(12,3) NOT NULL,

    previous_tare_weight DECIMAL(12,3) NOT NULL,
    new_tare_weight DECIMAL(12,3) NOT NULL,

    previous_quantity DECIMAL(12,3) NOT NULL,
    new_quantity DECIMAL(12,3) NOT NULL,

    previous_package_count INT NOT NULL,
    new_package_count INT NOT NULL,

    reason VARCHAR(500) NOT NULL,

    created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    CONSTRAINT uq_inventory_adjustments_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT uq_inventory_adjustments_transaction_line
        UNIQUE (organization_id, transaction_line_id),

    CONSTRAINT fk_inventory_adjustments_transaction_line
        FOREIGN KEY (organization_id, transaction_line_id)
        REFERENCES inventory_transaction_lines (organization_id, id)
        ON DELETE RESTRICT
        ON UPDATE RESTRICT,

    CONSTRAINT chk_inventory_adjustments_previous_weights
        CHECK (
            previous_gross_weight >= previous_tare_weight
            AND previous_tare_weight >= 0
        ),

    CONSTRAINT chk_inventory_adjustments_new_weights
        CHECK (
            new_gross_weight > new_tare_weight
            AND new_tare_weight >= 0
        ),

    CONSTRAINT chk_inventory_adjustments_quantities
        CHECK (
            previous_quantity >= 0
            AND new_quantity > 0
        ),

    CONSTRAINT chk_inventory_adjustments_package_counts
        CHECK (
            previous_package_count > 0
            AND new_package_count > 0
        ),

    CONSTRAINT chk_inventory_adjustments_reason
        CHECK (CHAR_LENGTH(TRIM(reason)) > 0)

) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;