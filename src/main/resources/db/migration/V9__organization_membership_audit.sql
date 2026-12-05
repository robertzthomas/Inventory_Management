CREATE TABLE organization_membership_audit (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    membership_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    previous_role VARCHAR(50) NOT NULL,
    new_role VARCHAR(50) NOT NULL,
    previous_active BOOLEAN NOT NULL,
    new_active BOOLEAN NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_membership_audit_history (organization_id, membership_id, id),
    CONSTRAINT fk_membership_audit_membership
        FOREIGN KEY (organization_id, membership_id)
        REFERENCES organization_memberships (organization_id, id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_membership_audit_actor
        FOREIGN KEY (actor_user_id)
        REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;
