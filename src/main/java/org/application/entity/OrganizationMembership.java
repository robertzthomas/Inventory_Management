package org.application.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
        name = "organization_memberships",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"organization_id", "user_id"})
        }
)
public class OrganizationMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private OrganizationRole role;

    @Column(name = "home_warehouse_id")
    private Long homeWarehouseId;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "removed_at")
    private LocalDateTime removedAt;

    @Column(name = "access_version", nullable = false)
    private long accessVersion;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    protected OrganizationMembership() {
    }

    public OrganizationMembership(
            Organization organization,
            User user,
            OrganizationRole role) {
        this.organization = organization;
        this.user = user;
        this.role = role;
    }

    public Long getHomeWarehouseId() {
        return homeWarehouseId;
    }

    public Long getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public void setOrganization(Organization organization) {
        this.organization = organization;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public OrganizationRole getRole() {
        return role;
    }

    public void setRole(OrganizationRole role) {
        this.role = role;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public LocalDateTime getRemovedAt() {
        return removedAt;
    }

    public void remove() {
        active = false;
        removedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public long getAccessVersion() {
        return accessVersion;
    }

    public void revokeExistingSessions() {
        accessVersion++;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}