package org.application.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.application.repo.InventoryUnitRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class InventoryLabelService {

    private final InventoryUnitRepository inventoryUnits;
    private final OrganizationContext organizationContext;
    private final PermissionService permissions;

    public InventoryLabelService(
            InventoryUnitRepository inventoryUnits, OrganizationContext organizationContext,
            PermissionService permissions) {
        this.inventoryUnits = inventoryUnits;
        this.organizationContext = organizationContext;
        this.permissions = permissions;
    }

    public Optional<Label> getLabel(long inventoryUnitId) {
        permissions.requirePermission(Permission.VIEW_INVENTORY);
        Long organizationId = organizationContext.getCurrentOrganizationId();
        return inventoryUnits.findByOrganization_IdAndId(organizationId, inventoryUnitId)
                .map(unit -> {
                    BitMatrix modules = encode(unit.getLabelCode());
                    return new Label(unit.getPalletNumber(), unit.getItem().getName(), unit.getLabelCode(),
                            modules.getWidth(), toDataUrl(modules));
                });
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

    public record Label(String palletNumber, String product, String labelCode, int modules, String qrImage) {
    }
}
