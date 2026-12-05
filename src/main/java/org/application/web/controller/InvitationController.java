package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.CreateInvitationRequest;
import org.application.dto.InvitationDto;
import org.application.service.InvitationEmailService;
import org.application.service.InvitationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users/invitations")
public class InvitationController {

    private final InvitationService invitations;
    private final InvitationEmailService email;

    public InvitationController(InvitationService invitations, InvitationEmailService email) {
        this.invitations = invitations;
        this.email = email;
    }

    @GetMapping
    public List<InvitationDto> list() {
        return invitations.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> invite(@Valid @RequestBody CreateInvitationRequest request) {
        email.invite(request);
        return Map.of("message", "Invitation sent.");
    }

    @PatchMapping("/{invitationId}/revoke")
    public Map<String, String> revoke(@PathVariable Long invitationId) {
        invitations.revoke(invitationId);
        return Map.of("message", "Invitation revoked.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> deliveryError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(Map.of("message", exception.getReason()));
    }
}
