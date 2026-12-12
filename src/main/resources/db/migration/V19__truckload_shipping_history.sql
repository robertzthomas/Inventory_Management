ALTER TABLE inventory_transactions
    ADD COLUMN shipment_id CHAR(36),
    ADD INDEX idx_shipments_org_group (organization_id, shipment_id, warehouse_id);

UPDATE inventory_transactions tx
JOIN outbound_scan_loads load_record ON load_record.organization_id = tx.organization_id
    AND load_record.id = tx.reference_number AND load_record.finished_at IS NOT NULL
JOIN locations stage ON stage.organization_id = load_record.organization_id
    AND stage.id = load_record.location_id AND stage.warehouse_id = tx.warehouse_id
SET tx.shipment_id = load_record.id
WHERE tx.transaction_type = 'SHIP' AND tx.notes = 'Scanner outbound load completed';
