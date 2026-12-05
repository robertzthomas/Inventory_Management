package org.application.web.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.application.service.InvitationService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class AcceptInvitationController {

    private final InvitationService invitations;

    public AcceptInvitationController(InvitationService invitations) {
        this.invitations = invitations;
    }

    @GetMapping("/accept-invitation")
    public String form(HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        return "accept-invitation";
    }

    @PostMapping("/accept-invitation")
    public String accept(
            @RequestParam String token, @RequestParam String firstName,
            @RequestParam String lastName, @RequestParam String password,
            @RequestParam String confirmPassword, Model model, HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        try {
            if (!password.equals(confirmPassword)) {
                throw new IllegalArgumentException("Passwords must match");
            }
            invitations.accept(token, firstName, lastName, password);
            return "redirect:/login?invitationAccepted";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("invitationError", exception.getMessage());
        } catch (DataIntegrityViolationException exception) {
            model.addAttribute("invitationError",
                    "This invitation is unavailable. Ask your administrator for a new link.");
        }
        if (token.matches("[A-Za-z0-9_-]{43}")) {
            model.addAttribute("invitationToken", token);
        }
        model.addAttribute("inviteFirstName", firstName);
        model.addAttribute("inviteLastName", lastName);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return "accept-invitation";
    }
}
