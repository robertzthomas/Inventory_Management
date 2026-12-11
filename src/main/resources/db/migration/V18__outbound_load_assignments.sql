ALTER TABLE outbound_scan_loads
    ADD COLUMN load_name VARCHAR(80),
    ADD COLUMN open_name VARCHAR(80)
        GENERATED ALWAYS AS (IF(finished_at IS NULL, COALESCE(load_name, ''), NULL)) VIRTUAL,
    ADD UNIQUE KEY uq_outbound_org_id (organization_id, id),
    ADD UNIQUE KEY uq_outbound_open_name (organization_id, location_id, open_name),
    DROP INDEX uq_outbound_open_location,
    DROP COLUMN open_location_id;

ALTER TABLE inventory_units
    ADD COLUMN outbound_load_id CHAR(36),
    ADD CONSTRAINT fk_inventory_outbound_load FOREIGN KEY (organization_id, outbound_load_id)
        REFERENCES outbound_scan_loads (organization_id, id);

UPDATE inventory_units u
JOIN outbound_scan_loads l ON l.organization_id = u.organization_id
    AND l.location_id = u.location_id AND l.finished_at IS NULL
SET u.outbound_load_id = l.id
WHERE u.status = 'STAGED';
