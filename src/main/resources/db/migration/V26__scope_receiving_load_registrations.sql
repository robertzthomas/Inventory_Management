-- Keep registrations backed by receipts. If a code was registered at multiple
-- warehouses, remove empty duplicates and retain the earliest empty registration
-- when the load has no receipts anywhere.
CREATE TEMPORARY TABLE duplicate_empty_receiving_loads AS
WITH receipt_history AS (
    SELECT DISTINCT tx.organization_id, tx.warehouse_id,
        CASE WHEN tx.reference_number REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}$'
            THEN tx.reference_number
            WHEN u.pallet_number REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}-[1-9][0-9]*$'
            THEN LEFT(u.pallet_number, 14)
        END AS load_code
    FROM inventory_transactions tx
    JOIN inventory_transaction_lines line
        ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
    JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
    WHERE tx.transaction_type = 'RECEIVE'
), registrations AS (
    SELECT l.organization_id, l.warehouse_id, l.load_code, history.load_code IS NOT NULL AS has_receipts,
        ROW_NUMBER() OVER (PARTITION BY l.organization_id, l.load_code
            ORDER BY (history.load_code IS NOT NULL) DESC, l.added_at, l.warehouse_id) AS position
    FROM supersack_receiving_loads l
    LEFT JOIN receipt_history history ON history.organization_id = l.organization_id
        AND history.warehouse_id = l.warehouse_id AND history.load_code = l.load_code
)
SELECT organization_id, warehouse_id, load_code
FROM registrations
WHERE NOT has_receipts AND position > 1;

DELETE l FROM supersack_receiving_loads l
JOIN duplicate_empty_receiving_loads stale
    ON stale.organization_id = l.organization_id
    AND stale.warehouse_id = l.warehouse_id
    AND stale.load_code = l.load_code;

DROP TEMPORARY TABLE duplicate_empty_receiving_loads;

ALTER TABLE supersack_receiving_loads
    ADD INDEX idx_supersack_load_organization_code (organization_id, load_code);
