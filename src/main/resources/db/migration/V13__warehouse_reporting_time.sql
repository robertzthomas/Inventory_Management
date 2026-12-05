ALTER TABLE warehouses
    ADD COLUMN time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC';

ALTER TABLE inventory_transactions
    ADD COLUMN transaction_utc DATETIME(6) NULL,
    ADD INDEX idx_inventory_transactions_warehouse_utc (organization_id, warehouse_id, transaction_utc);
