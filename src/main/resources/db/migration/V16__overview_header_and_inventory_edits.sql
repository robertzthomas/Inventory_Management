ALTER TABLE organizations
    ADD COLUMN overview_title VARCHAR(100) NOT NULL DEFAULT 'Good morning, team',
    ADD COLUMN overview_message VARCHAR(400) NOT NULL DEFAULT 'Here is what is happening across your inventory today.',
    ADD COLUMN overview_warning BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE inventory_adjustments ADD COLUMN edit_details TEXT NULL;

ALTER TABLE inventory_transaction_lines
    ADD COLUMN item_id_snapshot BIGINT NULL,
    ADD COLUMN sku_snapshot VARCHAR(100) NULL,
    ADD COLUMN item_name_snapshot VARCHAR(150) NULL,
    ADD COLUMN uom_snapshot VARCHAR(30) NULL,
    ADD COLUMN unit_number_snapshot VARCHAR(100) NULL;

UPDATE inventory_transaction_lines line
JOIN inventory_units unit ON unit.organization_id = line.organization_id AND unit.id = line.inventory_unit_id
JOIN items item ON item.organization_id = unit.organization_id AND item.id = unit.item_id
SET line.item_id_snapshot = item.id,
    line.sku_snapshot = item.sku,
    line.item_name_snapshot = item.name,
    line.uom_snapshot = item.unit_of_measure,
    line.unit_number_snapshot = unit.pallet_number;
