package org.application.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_transaction_lines")
public class InventoryTransactionLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private InventoryTransaction transaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inventory_unit_id")
    private InventoryUnit inventoryUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_location_id")
    private Location fromLocation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_location_id")
    private Location toLocation;

    @Column(name = "item_id_snapshot")
    private Long itemIdSnapshot;

    @Column(name = "sku_snapshot")
    private String skuSnapshot;

    @Column(name = "item_name_snapshot")
    private String itemNameSnapshot;

    @Column(name = "uom_snapshot")
    private String uomSnapshot;

    @Column(name = "unit_number_snapshot")
    private String unitNumberSnapshot;

    @Column(name = "quantity", nullable = false)
    private BigDecimal quantity;

    @Column(name = "weight", nullable = false)
    private BigDecimal weight;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(
            name = "created_at",
            insertable = false,
            updatable = false
    )
    private LocalDateTime createdAt;

    protected InventoryTransactionLine() {
    }

    public InventoryTransactionLine(
            Organization organization,
            InventoryTransaction transaction,
            InventoryUnit inventoryUnit,
            Location fromLocation,
            Location toLocation,
            BigDecimal quantity,
            BigDecimal weight) {

        this.organization = organization;
        this.transaction = transaction;
        this.inventoryUnit = inventoryUnit;
        Item item = inventoryUnit.getItem();
        this.itemIdSnapshot = item.getId();
        this.skuSnapshot = item.getSku();
        this.itemNameSnapshot = item.getName();
        this.uomSnapshot = item.getUnitOfMeasure();
        this.unitNumberSnapshot = inventoryUnit.getPalletNumber();
        this.fromLocation = fromLocation;
        this.toLocation = toLocation;
        this.quantity = quantity;
        this.weight = weight;
    }

    public Long getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public InventoryTransaction getTransaction() {
        return transaction;
    }

    public InventoryUnit getInventoryUnit() {
        return inventoryUnit;
    }

    public Location getFromLocation() {
        return fromLocation;
    }

    public Location getToLocation() {
        return toLocation;
    }

    public String getRecordedUnitNumber() {
        return unitNumberSnapshot == null ? inventoryUnit.getPalletNumber() : unitNumberSnapshot;
    }

    public String getRecordedItemName() {
        return itemNameSnapshot == null ? inventoryUnit.getItem().getName() : itemNameSnapshot;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getWeight() {
        return weight;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}