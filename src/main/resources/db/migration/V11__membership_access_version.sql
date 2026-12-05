ALTER TABLE organization_memberships
    ADD COLUMN access_version BIGINT NOT NULL DEFAULT 0;
