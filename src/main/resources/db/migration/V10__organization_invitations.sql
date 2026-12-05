CREATE TABLE organization_invitations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    invited_by BIGINT NOT NULL,
    email VARCHAR(255) NOT NULL,
    role_name VARCHAR(50) NOT NULL,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    accepted_at DATETIME(6),
    revoked_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_invitation_org_email UNIQUE (organization_id, email),
    CONSTRAINT uq_invitation_token UNIQUE (token_hash),
    CONSTRAINT fk_invitation_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_invitation_actor FOREIGN KEY (invited_by) REFERENCES users (id)
) ENGINE=InnoDB;
