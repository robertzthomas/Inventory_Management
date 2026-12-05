package org.application.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.application.dto.AccountDto;
import org.application.dto.ChangeAccountPasswordRequest;
import org.application.dto.UpdateAccountRequest;
import org.application.service.AccountService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public AccountDto getAccount() {
        return accounts.getAccount();
    }

    @PutMapping
    public AccountDto updateProfile(@Valid @RequestBody UpdateAccountRequest request) {
        return accounts.update(request);
    }

    @PostMapping("/password")
    public Map<String, Boolean> changePassword(
            @Valid @RequestBody ChangeAccountPasswordRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        accounts.changePassword(request);
        new SecurityContextLogoutHandler().logout(servletRequest, servletResponse,
                SecurityContextHolder.getContext().getAuthentication());
        return Map.of("updated", true);
    }
}
