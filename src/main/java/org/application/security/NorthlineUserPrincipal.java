package org.application.security;

import org.application.entity.OrganizationMembership;
import org.application.entity.User;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.util.Collection;
import java.util.List;

public class NorthlineUserPrincipal
        implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Long userId;
    private final String email;
    private final String firstName;
    private final String lastName;
    private final boolean enabled;
    private final Long membershipId;
    private final long credentialVersion;
    private final long membershipAccessVersion;

    private String passwordHash;

    public NorthlineUserPrincipal(User user, OrganizationMembership membership) {
        this.userId = user.getId();
        this.email = user.getEmail();
        this.firstName = user.getFirstName();
        this.lastName = user.getLastName();
        this.enabled = user.isEnabled();
        this.passwordHash = user.getPasswordHash();
        this.credentialVersion = user.getCredentialVersion();
        this.membershipId = membership.getId();
        this.membershipAccessVersion = membership.getAccessVersion();
    }

    public boolean matchesCredentials(User user) {
        return user.isEnabled() && user.getCredentialVersion() == credentialVersion;
    }

    public boolean matchesMembership(OrganizationMembership membership) {
        return membership.getId().equals(membershipId)
                && membership.getAccessVersion() == membershipAccessVersion;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }
}