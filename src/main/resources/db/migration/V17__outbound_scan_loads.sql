CREATE TABLE outbound_scan_loads (
    id CHAR(36) NOT NULL PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    opened_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at DATETIME(6),
    open_location_id BIGINT GENERATED ALWAYS AS (IF(finished_at IS NULL, location_id, NULL)) VIRTUAL,
    UNIQUE KEY uq_outbound_open_location (organization_id, open_location_id),
    CONSTRAINT fk_outbound_scan_load_location FOREIGN KEY (organization_id, location_id)
        REFERENCES locations (organization_id, id)
) ENGINE=InnoDB;
