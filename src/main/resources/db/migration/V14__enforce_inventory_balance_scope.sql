-- Preserve the original rows for every merged balance before enforcing one row per scope.
CREATE TABLE inventory_balance_merge_archive (
    balance_id BIGINT NOT NULL PRIMARY KEY,
    retained_balance_id BIGINT NOT NULL,
    organization_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT,
    item_id BIGINT NOT NULL,
    total_quantity DECIMAL(14,3) NOT NULL,
    total_weight DECIMAL(14,3) NOT NULL,
    pallet_count INT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    archived_at DATETIME(6) NOT NULL
) ENGINE=InnoDB;

CREATE TEMPORARY TABLE duplicate_inventory_balance_scopes AS
SELECT organization_id, warehouse_id, location_id, item_id,
       MIN(id) AS retained_id,
       SUM(total_quantity) AS combined_quantity,
       SUM(total_weight) AS combined_weight,
       SUM(pallet_count) AS combined_count
FROM inventory_balances
GROUP BY organization_id, warehouse_id, location_id, item_id
HAVING COUNT(*) > 1;

START TRANSACTION;

INSERT INTO inventory_balance_merge_archive (
    balance_id, retained_balance_id, organization_id, warehouse_id, location_id, item_id,
    total_quantity, total_weight, pallet_count, updated_at, archived_at
)
SELECT balance.id, duplicate.retained_id, balance.organization_id, balance.warehouse_id,
       balance.location_id, balance.item_id, balance.total_quantity, balance.total_weight,
       balance.pallet_count, balance.updated_at, UTC_TIMESTAMP(6)
FROM inventory_balances balance
JOIN duplicate_inventory_balance_scopes duplicate
    ON balance.organization_id = duplicate.organization_id
    AND balance.warehouse_id = duplicate.warehouse_id
    AND balance.location_id <=> duplicate.location_id
    AND balance.item_id = duplicate.item_id;

UPDATE inventory_balances balance
JOIN duplicate_inventory_balance_scopes duplicate ON balance.id = duplicate.retained_id
SET balance.total_quantity = duplicate.combined_quantity,
    balance.total_weight = duplicate.combined_weight,
    balance.pallet_count = duplicate.combined_count;

DELETE balance FROM inventory_balances balance
JOIN inventory_balance_merge_archive archive ON archive.balance_id = balance.id
WHERE archive.balance_id <> archive.retained_balance_id;

COMMIT;

DROP TEMPORARY TABLE duplicate_inventory_balance_scopes;

ALTER TABLE inventory_balances
    ADD COLUMN balance_location_scope BIGINT GENERATED ALWAYS AS (COALESCE(location_id, 0)) VIRTUAL,
    ADD CONSTRAINT uq_inventory_balance_scope
        UNIQUE (organization_id, warehouse_id, item_id, balance_location_scope);
