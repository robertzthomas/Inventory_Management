package org.application.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.application.repo.InventoryUnitRepository;
import org.application.repo.LocationRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true)
public class InventoryLabelService {

    private static final Pattern LOAD_PALLET = Pattern.compile("((?:CLO|MLO)-BIN[1-9][0-9]{6})-([1-9][0-9]*)");
    private static final DateTimeFormatter LABEL_DATE = DateTimeFormatter.ofPattern("M/d/uuuu");

    private final InventoryUnitRepository inventoryUnits;
    private final LocationRepository locations;
    private final OrganizationContext organizationContext;
    private final PermissionService permissions;
    private final ScannerWorkflowService scanner;
    private final InventoryReceivingService receiving;

    public InventoryLabelService(
            InventoryUnitRepository inventoryUnits, LocationRepository locations, OrganizationContext organizationContext,
            PermissionService permissions, ScannerWorkflowService scanner, InventoryReceivingService receiving) {
        this.inventoryUnits = inventoryUnits;
        this.locations = locations;
        this.organizationContext = organizationContext;
        this.permissions = permissions;
        this.scanner = scanner;
        this.receiving = receiving;
    }

    public Optional<Label> getLabel(long inventoryUnitId) {
        permissions.requirePermission(Permission.VIEW_INVENTORY);
        Long organizationId = organizationContext.getCurrentOrganizationId();
        return inventoryUnits.findByOrganization_IdAndId(organizationId, inventoryUnitId)
                .map(unit -> label(unit.getPalletNumber(), unit.getItem().getName(), unit.getLabelCode(),
                        productPrint(unit.getPalletNumber(), unit.getItem().getSku(), unit.getNetWeight(),
                                () -> receiving.receiptDate(organizationId, inventoryUnitId).orElseGet(() ->
                                        unit.getCreatedAt().atOffset(ZoneOffset.UTC)
                                                .atZoneSameInstant(ZoneId.of(unit.getWarehouse().getTimeZone())).toLocalDate()))));
    }

    public List<Label> getReceivingLoadLabels(Long warehouseId, String loadCode) {
        return receiving.receipts(warehouseId, loadCode).rows().stream()
                .map(row -> label(row.palletNumber(), row.product(), row.labelCode(),
                        productPrint(row.palletNumber(), row.sku(), row.weight(),
                                () -> row.receivedAt().atZone(ZoneId.of(row.warehouseTimeZone())).toLocalDate())))
                .toList();
    }

    public Optional<Label> getScannerLabel(String kind, Long locationId, String loadId) {
        permissions.requirePermission(Permission.MOVE_INVENTORY);
        if ("INBOUND".equals(kind)) return Optional.of(label("Inbound", "Scan before putting away units", "NL:INBOUND"));
        if ("CANCEL".equals(kind)) return Optional.of(label("Cancel scan mode", "Leaves staged units in place", "NL:CANCEL"));
        if (("LOAD".equals(kind) || "DONE".equals(kind)) && locationId != null && loadId != null) {
            var load = scanner.loadForLabel(locationId, loadId);
            String action = "LOAD".equals(kind) ? "Stage" : "Finish";
            return Optional.of(label(action + " · " + load.name(), "Outbound load",
                    "NL:" + kind + ":" + locationId + ":" + load.id()));
        }
        if (!"LOCATION".equals(kind) && !"OUTBOUND".equals(kind) && !"FINISH".equals(kind)) {
            return Optional.empty();
        }
        if (locationId == null) return Optional.empty();
        if (!"LOCATION".equals(kind)) permissions.requirePermission(Permission.SHIP_INVENTORY);
        return locations.findByOrganization_IdAndId(organizationContext.getCurrentOrganizationId(), locationId)
                .filter(location -> location.isActive() && location.getWarehouse().isActive())
                .filter(location -> "LOCATION".equals(kind) != "OUTBOUND_SCAN".equals(location.getLocationType()))
                .map(location -> label(switch (kind) {
                    case "OUTBOUND" -> "Outbound " + location.getCode();
                    case "FINISH" -> "Finish " + location.getCode();
                    default -> location.getCode();
                }, location.getWarehouse().getName(), "NL:" + kind + ":" + locationId));
    }

    private Label label(String title, String description, String code) {
        return label(title, description, code, null);
    }

    private Label label(String title, String description, String code, ProductPrint productPrint) {
        BitMatrix modules = encode(code);
        return new Label(title, description, code, modules.getWidth(), toDataUrl(modules), productPrint);
    }

    private ProductPrint productPrint(String pallet, String sku, BigDecimal netWeight, Supplier<LocalDate> date) {
        var parts = LOAD_PALLET.matcher(pallet);
        if (!parts.matches()) return null;
        return new ProductPrint(sku, parts.group(1), parts.group(2),
                netWeight.stripTrailingZeros().toPlainString(), LABEL_DATE.format(date.get()));
    }

    private BitMatrix encode(String text) {
        try {
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, Map.of(
                    EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name(),
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 4));
        } catch (WriterException exception) {
            throw new IllegalStateException("Unable to encode inventory label", exception);
        }
    }

    private String toDataUrl(BitMatrix modules) {
        int scale = 8;
        int size = modules.getWidth() * scale;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                image.setRGB(x, y, modules.get(x / scale, y / scale) ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to render inventory label", exception);
        }
    }

    public record ProductPrint(String sku, String loadNumber, String unitNumber, String netWeight, String date) {}

    public record Label(String palletNumber, String product, String labelCode, int modules, String qrImage, ProductPrint productPrint) {
    }
}
