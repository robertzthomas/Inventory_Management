package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.OverviewHeaderDto;
import org.application.service.OverviewHeaderService;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OverviewHeaderController {

    private final OverviewHeaderService headers;

    public OverviewHeaderController(OverviewHeaderService headers) {
        this.headers = headers;
    }

    @PutMapping("/api/overview/header")
    public OverviewHeaderDto update(@Valid @RequestBody OverviewHeaderDto request) {
        return headers.update(request);
    }
}
