
-- ============================================================
-- V6: Custom Field Definitions
-- ============================================================

-- ------------------------------------------------------------
-- Custom Field Definitions
-- Allows each organization to define additional fields
-- for its inventory records.
--
-- Examples:
-- Supplier Name, Lot Number, Purchase Order,
-- Color, Material Grade.
--
-- supported field types:
-- TEXT, NUMBER, DECIMAL, BOOLEAN, DATE
-- ------------------------------------------------------------

CREATE TABLE custom_field_definitions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,

    name VARCHAR(100) NOT NULL,
    field_key VARCHAR(100) NOT NULL,
    field_type VARCHAR(30) NOT NULL,
    description VARCHAR(500),

    required BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INT NOT NULL DEFAULT 0,

    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_custom_field_definitions PRIMARY KEY (id),

    CONSTRAINT uq_custom_fields_org_key
        UNIQUE (organization_id, field_key),

    CONSTRAINT uq_custom_fields_org_id
        UNIQUE (organization_id, id),

    CONSTRAINT fk_custom_fields_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT chk_custom_fields_type
        CHECK (field_type IN (
            'TEXT',
            'NUMBER',
            'DECIMAL',
            'BOOLEAN',
            'DATE'
        )),

    CONSTRAINT chk_custom_fields_display_order
        CHECK (display_order >= 0)
) ENGINE=InnoDB;
