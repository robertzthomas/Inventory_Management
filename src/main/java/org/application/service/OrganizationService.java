package org.application.service;

import org.application.entity.Organization;
import org.application.repo.OrganizationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class OrganizationService {

    private final OrganizationRepository organizationRepository;

    public OrganizationService(
            OrganizationRepository organizationRepository) {
        this.organizationRepository = organizationRepository;
    }

    public Optional<Organization> getActiveOrganization(
            Long organizationId) {
        return organizationRepository
                .findByIdAndActiveTrue(organizationId);
    }

    public Optional<Organization> getActiveOrganizationBySlug(
            String slug) {
        return organizationRepository
                .findBySlugAndActiveTrue(slug);
    }
}