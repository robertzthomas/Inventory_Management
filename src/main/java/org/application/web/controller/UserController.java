package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.OrganizationUserDto;
import org.application.dto.UpdateOrganizationUserRoleRequest;
import org.application.service.UserService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public List<OrganizationUserDto> getUsers() {
        return userService.getUsers();
    }

    @GetMapping("/{userId}")
    public OrganizationUserDto getUser(@PathVariable Long userId) {
        return userService.getUser(userId);
    }

    @PatchMapping("/{userId}/role")
    public OrganizationUserDto updateRole(
            @PathVariable Long userId, @Valid @RequestBody UpdateOrganizationUserRoleRequest request) {
        return userService.updateRole(userId, request);
    }

    @PatchMapping("/{userId}/activate")
    public OrganizationUserDto activate(@PathVariable Long userId) {
        return userService.setMembershipActive(userId, true);
    }

    @PatchMapping("/{userId}/deactivate")
    public OrganizationUserDto deactivate(@PathVariable Long userId) {
        return userService.setMembershipActive(userId, false);
    }

    @DeleteMapping("/{userId}")
    public OrganizationUserDto remove(@PathVariable Long userId) {
        return userService.removeMembership(userId);
    }
}
