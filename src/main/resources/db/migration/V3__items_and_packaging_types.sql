
-- ============================================================
-- V3: Items and Packaging Types
-- ============================================================

-- ------------------------------------------------------------
-- Items
-- Materials or products tracked by an organization.
-- Examples: A Grade Pellets, C Grade Pellets, Fluff, Powder.
-- ------------------------------------------------------------

CREATE TABLE items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    sku VARCHAR(100) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    unit_of_measure VARCHAR(30) NOT NULL DEFAULT 'LB',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_items PRIMARY KEY (id),
    CONSTRAINT uq_items_org_sku UNIQUE (organization_id, sku),
    CONSTRAINT uq_items_org_id UNIQUE (organization_id, id),

    CONSTRAINT fk_items_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;


-- ------------------------------------------------------------
-- Packaging Types
-- Examples: Supersack, Bin, Drum, Gaylord.
-- ------------------------------------------------------------

CREATE TABLE packaging_types (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    CONSTRAINT pk_packaging_types PRIMARY KEY (id),
    CONSTRAINT uq_packaging_types_org_name UNIQUE (organization_id, name),
    CONSTRAINT uq_packaging_types_org_id UNIQUE (organization_id, id),

    CONSTRAINT fk_packaging_types_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations (id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;
