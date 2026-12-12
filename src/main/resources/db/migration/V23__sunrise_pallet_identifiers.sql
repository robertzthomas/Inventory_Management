CREATE TABLE inventory_label_aliases (
    organization_id BIGINT NOT NULL,
    label_code VARCHAR(150) NOT NULL,
    inventory_unit_id BIGINT NOT NULL,
    PRIMARY KEY (organization_id, label_code),
    CONSTRAINT fk_inventory_label_alias_unit FOREIGN KEY (organization_id, inventory_unit_id)
        REFERENCES inventory_units (organization_id, id)
) ENGINE=InnoDB;

START TRANSACTION;

-- Divide the legacy Sunrise demo inventory into synthetic loads. Reserve CLO
-- loads 111–125 for the sample warehouse and keep existing MLO prefixes.
CREATE TEMPORARY TABLE sunrise_pallet_renumber AS
WITH legacy AS (
    SELECT u.id, u.organization_id, u.label_code,
        CASE WHEN w.code = 'SAMPLE_WAREHOUSE' THEN 'sample'
             WHEN u.label_code LIKE 'MLO-BIN-%' THEN 'mlo' ELSE 'clo' END AS series
    FROM inventory_units u
    JOIN warehouses w ON w.id = u.warehouse_id AND w.organization_id = u.organization_id
    JOIN organizations o ON o.id = u.organization_id
    WHERE o.slug = 'sunrise-test'
      AND ((w.name = 'spring_valley' AND u.label_code REGEXP '^(CLO|MLO)-BIN-[0-9]{7}$')
        OR (w.code = 'SAMPLE_WAREHOUSE' AND u.label_code LIKE 'SAMPLE-%'
            AND EXISTS (
                SELECT 1 FROM inventory_units source
                JOIN warehouses home ON home.id = source.warehouse_id AND home.organization_id = source.organization_id
                WHERE source.organization_id = u.organization_id AND home.name = 'spring_valley'
                    AND source.label_code REGEXP '^(CLO|MLO)-BIN-[0-9]{7}$'
            )))
), batches AS (
    SELECT legacy.*, CASE series
        WHEN 'sample' THEN 110 + NTILE(15) OVER (PARTITION BY series ORDER BY id)
        WHEN 'mlo' THEN NTILE(95) OVER (PARTITION BY series ORDER BY id)
        ELSE NTILE(110) OVER (PARTITION BY series ORDER BY id)
    END AS load_number
    FROM legacy
)
SELECT id, organization_id, label_code AS old_label,
    CONCAT(IF(series = 'mlo', 'MLO', 'CLO'), '-BIN', 2260000 + load_number, '-',
        ROW_NUMBER() OVER (PARTITION BY series, load_number ORDER BY id)) AS pallet_id
FROM batches;

INSERT INTO inventory_label_aliases (organization_id, label_code, inventory_unit_id)
SELECT organization_id, old_label, id FROM sunrise_pallet_renumber;

UPDATE inventory_units unit
JOIN sunrise_pallet_renumber renamed ON renamed.organization_id = unit.organization_id AND renamed.id = unit.id
SET unit.pallet_number = renamed.pallet_id, unit.label_code = renamed.pallet_id;

DROP TEMPORARY TABLE sunrise_pallet_renumber;

COMMIT;
