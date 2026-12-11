START TRANSACTION;

SET @sunrise_source = (
    SELECT w.id
    FROM warehouses w
    JOIN organizations o ON o.id = w.organization_id
    WHERE o.slug = 'sunrise-test' AND w.code = 'TEST-WH-01'
);

UPDATE warehouses SET name = 'spring_valley' WHERE id = @sunrise_source;

INSERT INTO warehouses (organization_id, name, code, time_zone, country)
SELECT organization_id, 'sample_warehouse', 'SAMPLE_WAREHOUSE', time_zone, country
FROM warehouses
WHERE id = @sunrise_source;

SET @sunrise_sample = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO locations (organization_id, warehouse_id, name, code, location_type)
SELECT organization_id, @sunrise_sample, name, code, location_type
FROM locations
WHERE warehouse_id = @sunrise_source AND active;

UPDATE locations sample
JOIN locations source ON source.warehouse_id = @sunrise_source AND source.code = sample.code
JOIN locations source_parent ON source_parent.id = source.parent_location_id
JOIN locations sample_parent ON sample_parent.warehouse_id = @sunrise_sample
    AND sample_parent.code = source_parent.code
SET sample.parent_location_id = sample_parent.id
WHERE sample.warehouse_id = @sunrise_sample;

-- Take half the available units, rounding up and cycling through products.
-- Sample identifiers are independent of the source pallet and scanner labels.
INSERT INTO inventory_units (organization_id, warehouse_id, location_id, item_id,
    packaging_type_id, pallet_number, label_code, gross_weight, tare_weight, package_count, quantity)
WITH by_product AS (
    SELECT u.*, ROW_NUMBER() OVER (PARTITION BY item_id ORDER BY id) AS product_position
    FROM inventory_units u
    WHERE u.warehouse_id = @sunrise_source AND u.status = 'AVAILABLE'
), ranked AS (
    SELECT by_product.*, ROW_NUMBER() OVER (ORDER BY product_position, item_id, id) AS sample_position,
        COUNT(*) OVER () AS total_units
    FROM by_product
)
SELECT u.organization_id, @sunrise_sample, sample.id, u.item_id, u.packaging_type_id,
    CONCAT('SAMPLE-', @sunrise_sample, '-', u.id), CONCAT('SAMPLE-', @sunrise_sample, '-', u.id),
    u.gross_weight, u.tare_weight, u.package_count, u.quantity
FROM ranked u
LEFT JOIN locations source ON source.id = u.location_id
LEFT JOIN locations sample ON sample.warehouse_id = @sunrise_sample AND sample.code = source.code
WHERE u.sample_position <= CEIL(u.total_units / 2);

INSERT INTO inventory_balances (organization_id, warehouse_id, location_id, item_id,
    total_quantity, total_weight, pallet_count)
SELECT organization_id, warehouse_id, location_id, item_id, SUM(quantity), SUM(net_weight), COUNT(*)
FROM inventory_units
WHERE warehouse_id = @sunrise_sample
GROUP BY organization_id, warehouse_id, location_id, item_id;

-- Record opening stock as sample receipts so the new inventory appears in Analytics.
INSERT INTO inventory_transactions (organization_id, warehouse_id, transaction_type,
    reference_number, notes, transaction_date, transaction_utc)
SELECT w.organization_id, w.id, 'RECEIVE', 'SAMPLE-OPENING', 'Sample warehouse opening inventory',
    COALESCE(CONVERT_TZ(UTC_TIMESTAMP(6), '+00:00', w.time_zone), UTC_TIMESTAMP(6)), UTC_TIMESTAMP(6)
FROM warehouses w
WHERE w.id = @sunrise_sample AND EXISTS (SELECT 1 FROM inventory_units u WHERE u.warehouse_id = w.id);

INSERT INTO inventory_transaction_lines (organization_id, transaction_id, inventory_unit_id,
    to_location_id, quantity, weight, item_id_snapshot, sku_snapshot, item_name_snapshot,
    uom_snapshot, unit_number_snapshot)
SELECT u.organization_id, tx.id, u.id, u.location_id, u.quantity, u.net_weight,
    i.id, i.sku, i.name, i.unit_of_measure, u.pallet_number
FROM inventory_transactions tx
JOIN inventory_units u ON u.organization_id = tx.organization_id AND u.warehouse_id = tx.warehouse_id
JOIN items i ON i.organization_id = u.organization_id AND i.id = u.item_id
WHERE tx.warehouse_id = @sunrise_sample AND tx.reference_number = 'SAMPLE-OPENING';

COMMIT;
