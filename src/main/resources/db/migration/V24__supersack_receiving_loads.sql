CREATE TABLE supersack_receiving_loads (
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    load_code VARCHAR(14) NOT NULL,
    PRIMARY KEY (organization_id, warehouse_id, load_code),
    CONSTRAINT fk_supersack_receiving_load_warehouse FOREIGN KEY (organization_id, warehouse_id)
        REFERENCES warehouses (organization_id, id)
) ENGINE=InnoDB;

INSERT INTO supersack_receiving_loads (organization_id, warehouse_id, load_code)
SELECT DISTINCT organization_id, warehouse_id, LEFT(pallet_number, 14)
FROM inventory_units
WHERE pallet_number REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}-[1-9][0-9]*$';
