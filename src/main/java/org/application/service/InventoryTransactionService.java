package org.application.service;

import org.application.dto.InventoryAdjustmentDto;
import org.application.dto.InventoryTransactionDto;
import org.application.dto.InventoryTransactionLineDto;

import org.application.entity.InventoryAdjustment;
import org.application.entity.InventoryTransaction;
import org.application.entity.InventoryTransactionLine;
import org.application.entity.Location;
import org.application.entity.User;

import org.application.enums.InventoryTransactionType;

import org.application.repo.InventoryAdjustmentRepository;
import org.application.repo.InventoryTransactionRepository;
import org.application.repo.InventoryTransactionLineRepository;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class InventoryTransactionService {

    private final InventoryTransactionRepository transactionRepository;
    private final InventoryTransactionLineRepository transactionLineRepository;
    private final InventoryAdjustmentRepository adjustmentRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryTransactionService(
            InventoryTransactionRepository transactionRepository,
            InventoryTransactionLineRepository transactionLineRepository,
            InventoryAdjustmentRepository adjustmentRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.transactionRepository = transactionRepository;
        this.transactionLineRepository = transactionLineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    public Page<InventoryTransactionDto> getTransactions(
            InventoryTransactionType transactionType,
            Pageable pageable) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        if (transactionType == null) {

            return transactionRepository
                    .findAllByOrganization_IdOrderByTransactionDateDescIdDesc(
                            organizationId,
                            pageable
                    )
                    .map(this::toTransactionDto);
        }

        return transactionRepository
                .findAllByOrganization_IdAndTransactionTypeOrderByTransactionDateDescIdDesc(
                        organizationId,
                        transactionType.name(),
                        pageable
                )
                .map(this::toTransactionDto);
    }

    public InventoryTransactionDto getTransaction(
            Long transactionId) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        return toTransactionDto(
                findTransaction(
                        organizationId,
                        transactionId
                )
        );
    }

    public List<InventoryTransactionLineDto> getTransactionLines(
            Long transactionId) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        findTransaction(
                organizationId,
                transactionId
        );

        return transactionLineRepository
                .findAllByOrganization_IdAndTransaction_IdOrderByIdAsc(
                        organizationId,
                        transactionId
                )
                .stream()
                .map(this::toTransactionLineDto)
                .toList();
    }

    public InventoryAdjustmentDto getAdjustment(
            Long transactionLineId) {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        InventoryAdjustment adjustment = adjustmentRepository
                .findByOrganization_IdAndTransactionLine_Id(
                        organizationId,
                        transactionLineId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Inventory adjustment not found"
                ));

        return toAdjustmentDto(adjustment);
    }

    private InventoryTransaction findTransaction(
            Long organizationId,
            Long transactionId) {

        return transactionRepository
                .findByOrganization_IdAndId(
                        organizationId,
                        transactionId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Inventory transaction not found"
                ));
    }

    private InventoryTransactionDto toTransactionDto(
            InventoryTransaction transaction) {

        User performedBy = transaction.getPerformedBy();

        return new InventoryTransactionDto(
                transaction.getId(),

                transaction.getWarehouse().getId(),
                transaction.getWarehouse().getName(),

                transaction.getTransactionType(),
                transaction.getReferenceNumber(),
                transaction.getNotes(),

                performedBy != null
                        ? performedBy.getId()
                        : null,

                getUserDisplayName(performedBy),

                transaction.getTransactionDate(),
                transaction.getCreatedAt()
        );
    }

    private InventoryTransactionLineDto toTransactionLineDto(
            InventoryTransactionLine line) {

        Location fromLocation = line.getFromLocation();
        Location toLocation = line.getToLocation();

        return new InventoryTransactionLineDto(
                line.getId(),
                line.getTransaction().getId(),

                line.getInventoryUnit().getId(),
                line.getRecordedUnitNumber(),
                line.getRecordedItemName(),

                fromLocation != null
                        ? fromLocation.getId()
                        : null,

                fromLocation != null
                        ? fromLocation.getName()
                        : null,

                fromLocation != null
                        ? fromLocation.getCode()
                        : null,

                toLocation != null
                        ? toLocation.getId()
                        : null,

                toLocation != null
                        ? toLocation.getName()
                        : null,

                toLocation != null
                        ? toLocation.getCode()
                        : null,

                line.getQuantity(),
                line.getWeight(),

                line.getNotes(),

                line.getCreatedAt()
        );
    }

    private InventoryAdjustmentDto toAdjustmentDto(
            InventoryAdjustment adjustment) {

        return new InventoryAdjustmentDto(
                adjustment.getId(),
                adjustment.getTransactionLine().getId(),

                adjustment.getPreviousGrossWeight(),
                adjustment.getNewGrossWeight(),

                adjustment.getPreviousTareWeight(),
                adjustment.getNewTareWeight(),

                adjustment.getPreviousNetWeight(),
                adjustment.getNewNetWeight(),
                adjustment.getNetWeightChange(),

                adjustment.getPreviousQuantity(),
                adjustment.getNewQuantity(),
                adjustment.getQuantityChange(),

                adjustment.getPreviousPackageCount(),
                adjustment.getNewPackageCount(),
                adjustment.getPackageCountChange(),

                adjustment.getReason(),
                adjustment.getEditDetails(),

                adjustment.getCreatedAt()
        );
    }

    private String getUserDisplayName(User user) {

        if (user == null) {
            return "Unknown user";
        }

        String firstName = user.getFirstName() != null
                ? user.getFirstName()
                : "";

        String lastName = user.getLastName() != null
                ? user.getLastName()
                : "";

        String fullName = (firstName + " " + lastName).strip();

        return fullName.isBlank()
                ? user.getEmail()
                : fullName;
    }
}