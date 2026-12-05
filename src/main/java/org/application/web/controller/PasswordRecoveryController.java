package org.application.web.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.application.security.EmailLinkToken;
import org.application.service.PasswordRecoveryEmailService;
import org.application.service.PasswordRecoveryService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PasswordRecoveryController {

    private final PasswordRecoveryEmailService email;
    private final PasswordRecoveryService recovery;

    public PasswordRecoveryController(PasswordRecoveryEmailService email, PasswordRecoveryService recovery) {
        this.email = email;
        this.recovery = recovery;
    }

    @GetMapping("/forgot-password")
    public String forgot() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String requestReset(@RequestParam String email) {
        this.email.requestReset(email);
        return "redirect:/forgot-password?requested";
    }

    @GetMapping("/reset-password")
    public String form(HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String reset(
            @RequestParam String token, @RequestParam String password, @RequestParam String confirmPassword,
            Model model, HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        try {
            if (!password.equals(confirmPassword)) {
                throw new IllegalArgumentException("Passwords must match");
            }
            recovery.reset(token, password);
            return "redirect:/login?passwordReset";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("invitationError", exception.getMessage());
        }
        if (EmailLinkToken.isValid(token)) {
            model.addAttribute("invitationToken", token);
        }
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return "reset-password";
    }
}
