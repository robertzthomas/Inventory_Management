package org.application.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

@Entity
@Table(name = "inventory_transactions")
public class InventoryTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Column(name = "transaction_type", nullable = false)
    private String transactionType;

    @Column(name = "reference_number")
    private String referenceNumber;

    @Column(name = "shipment_id", length = 36)
    private String shipmentId;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "performed_by")
    private User performedBy;

    @Column(name = "transaction_date", nullable = false)
    private LocalDateTime transactionDate;

    @Column(name = "transaction_utc")
    private LocalDateTime transactionUtc;

    @Column(
            name = "created_at",
            insertable = false,
            updatable = false
    )
    private LocalDateTime createdAt;

    protected InventoryTransaction() {
    }

    public InventoryTransaction(
            Organization organization,
            Warehouse warehouse,
            String transactionType,
            User performedBy) {

        this.organization = organization;
        this.warehouse = warehouse;
        this.transactionType = transactionType;
        this.performedBy = performedBy;
        Instant now = Instant.now();
        this.transactionUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        this.transactionDate = LocalDateTime.ofInstant(now, ZoneId.of(warehouse.getTimeZone()));
    }

    public Long getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public Warehouse getWarehouse() {
        return warehouse;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public void setReferenceNumber(String referenceNumber) {
        this.referenceNumber = referenceNumber;
    }

    public void setShipmentId(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public User getPerformedBy() {
        return performedBy;
    }

    public LocalDateTime getTransactionDate() {
        return transactionDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}