ALTER TABLE organization_memberships
    ADD COLUMN removed_at DATETIME(6) NULL,
    ADD CONSTRAINT chk_removed_membership_inactive
        CHECK (removed_at IS NULL OR active = FALSE);

ALTER TABLE organization_membership_audit
    ADD COLUMN change_type VARCHAR(20) NOT NULL DEFAULT 'UPDATE';
