package org.application.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_adjustments")
public class InventoryAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_line_id", nullable = false)
    private InventoryTransactionLine transactionLine;

    @Column(
            name = "previous_gross_weight",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal previousGrossWeight;

    @Column(
            name = "new_gross_weight",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal newGrossWeight;

    @Column(
            name = "previous_tare_weight",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal previousTareWeight;

    @Column(
            name = "new_tare_weight",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal newTareWeight;

    @Column(
            name = "previous_quantity",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal previousQuantity;

    @Column(
            name = "new_quantity",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal newQuantity;

    @Column(name = "previous_package_count", nullable = false)
    private Integer previousPackageCount;

    @Column(name = "new_package_count", nullable = false)
    private Integer newPackageCount;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "edit_details", columnDefinition = "TEXT")
    private String editDetails;

    @Column(
            name = "created_at",
            nullable = false,
            insertable = false,
            updatable = false
    )
    private LocalDateTime createdAt;

    protected InventoryAdjustment() {
    }

    public InventoryAdjustment(
            Organization organization,
            InventoryTransactionLine transactionLine,
            BigDecimal previousGrossWeight,
            BigDecimal newGrossWeight,
            BigDecimal previousTareWeight,
            BigDecimal newTareWeight,
            BigDecimal previousQuantity,
            BigDecimal newQuantity,
            Integer previousPackageCount,
            Integer newPackageCount,
            String reason) {

        this.organization = organization;
        this.transactionLine = transactionLine;

        this.previousGrossWeight = previousGrossWeight;
        this.newGrossWeight = newGrossWeight;

        this.previousTareWeight = previousTareWeight;
        this.newTareWeight = newTareWeight;

        this.previousQuantity = previousQuantity;
        this.newQuantity = newQuantity;

        this.previousPackageCount = previousPackageCount;
        this.newPackageCount = newPackageCount;

        this.reason = reason;
    }

    public Long getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public InventoryTransactionLine getTransactionLine() {
        return transactionLine;
    }

    public BigDecimal getPreviousGrossWeight() {
        return previousGrossWeight;
    }

    public BigDecimal getNewGrossWeight() {
        return newGrossWeight;
    }

    public BigDecimal getPreviousTareWeight() {
        return previousTareWeight;
    }

    public BigDecimal getNewTareWeight() {
        return newTareWeight;
    }

    public BigDecimal getPreviousQuantity() {
        return previousQuantity;
    }

    public BigDecimal getNewQuantity() {
        return newQuantity;
    }

    public Integer getPreviousPackageCount() {
        return previousPackageCount;
    }

    public Integer getNewPackageCount() {
        return newPackageCount;
    }

    public String getEditDetails() {
        return editDetails;
    }

    public void setEditDetails(String editDetails) {
        this.editDetails = editDetails;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    @Transient
    public BigDecimal getPreviousNetWeight() {
        return previousGrossWeight.subtract(previousTareWeight);
    }

    @Transient
    public BigDecimal getNewNetWeight() {
        return newGrossWeight.subtract(newTareWeight);
    }

    @Transient
    public BigDecimal getNetWeightChange() {
        return getNewNetWeight().subtract(getPreviousNetWeight());
    }

    @Transient
    public BigDecimal getQuantityChange() {
        return newQuantity.subtract(previousQuantity);
    }

    @Transient
    public Integer getPackageCountChange() {
        return newPackageCount - previousPackageCount;
    }
}