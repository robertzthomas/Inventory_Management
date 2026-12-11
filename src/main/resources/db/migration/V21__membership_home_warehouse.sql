ALTER TABLE organization_memberships
    ADD COLUMN home_warehouse_id BIGINT NULL,
    ADD CONSTRAINT fk_membership_home_warehouse
        FOREIGN KEY (organization_id, home_warehouse_id)
        REFERENCES warehouses (organization_id, id);

UPDATE organization_memberships membership
JOIN (
    SELECT organization_id, MIN(id) AS warehouse_id
    FROM warehouses
    GROUP BY organization_id
) home ON home.organization_id = membership.organization_id
SET membership.home_warehouse_id = home.warehouse_id;
