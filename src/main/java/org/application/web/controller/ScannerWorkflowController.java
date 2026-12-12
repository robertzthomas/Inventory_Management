package org.application.web.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.application.service.ScannerWorkflowService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/inventory/scanner")
public class ScannerWorkflowController {
    private final ScannerWorkflowService scanner;

    public ScannerWorkflowController(ScannerWorkflowService scanner) {
        this.scanner = scanner;
    }

    @PostMapping("/putaway")
    public ScannerWorkflowService.Result putAway(@Valid @RequestBody Scan request) {
        return scanner.putAway(request.locationId(), request.labelCode());
    }

    @PostMapping("/open")
    public ScannerWorkflowService.Result open(@Valid @RequestBody Scan request) {
        return scanner.openLoad(request.locationId(), request.loadId());
    }

    @PostMapping("/stage")
    public ScannerWorkflowService.Result stage(@Valid @RequestBody Scan request) {
        return scanner.stage(request.locationId(), request.loadId(), request.labelCode());
    }

    @PostMapping("/finish")
    public ScannerWorkflowService.Result finish(@Valid @RequestBody Scan request) {
        return scanner.finish(request.locationId(), request.loadId());
    }

    @GetMapping("/loads")
    public List<ScannerWorkflowService.Load> list(@RequestParam @Positive long locationId) {
        return scanner.listLoads(locationId);
    }

    @PostMapping("/loads")
    public ScannerWorkflowService.Load create(@Valid @RequestBody CreateLoad request) {
        return scanner.createLoad(request.locationId(), request.name());
    }

    public record CreateLoad(@NotNull @Positive Long locationId, @NotBlank @Size(max = 80) String name) {}

    public record Scan(@NotNull @Positive Long locationId, @Size(max = 36) String loadId,
                       @Size(max = 150) String labelCode) {}
}
