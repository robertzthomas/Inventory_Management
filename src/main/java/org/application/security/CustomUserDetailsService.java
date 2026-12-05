package org.application.security;

import org.application.entity.OrganizationMembership;
import org.application.entity.User;
import org.application.repo.OrganizationMembershipRepository;
import org.application.repo.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Transactional(readOnly = true)
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    private final OrganizationMembershipRepository membershipRepository;

    public CustomUserDetailsService(
            UserRepository userRepository, OrganizationMembershipRepository membershipRepository) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email)
            throws UsernameNotFoundException {

        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() ->
                        new UsernameNotFoundException("User not found"));

        List<OrganizationMembership> memberships = membershipRepository
                .findAllByUser_IdAndActiveTrueAndOrganization_ActiveTrue(user.getId());
        if (memberships.size() != 1) {
            throw new UsernameNotFoundException("Account has no usable organization membership");
        }
        return new NorthlineUserPrincipal(user, memberships.getFirst());
    }
}