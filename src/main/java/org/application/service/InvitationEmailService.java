package org.application.service;

import org.application.dto.CreateInvitationRequest;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Set;

@Service
public class InvitationEmailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(InvitationEmailService.class);

    private final InvitationService invitations;
    private final PermissionService permissions;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;
    private final String baseUrl;

    public InvitationEmailService(
            InvitationService invitations, PermissionService permissions,
            ObjectProvider<JavaMailSender> mail,
            @Value("${northline.mail.from:}") String from,
            @Value("${northline.public-base-url:}") String baseUrl) {
        this.invitations = invitations;
        this.permissions = permissions;
        this.mail = mail;
        this.from = from.strip();
        this.baseUrl = baseUrl.strip();
    }

    public void invite(CreateInvitationRequest request) {
        permissions.requirePermission(Permission.MANAGE_USERS);
        if (!available()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Invitation email is unavailable. Contact your Northline administrator.");
        }

        // Issue commits before SMTP so the emailed link is usable immediately.
        InvitationService.Delivery delivery = invitations.issue(request);
        String link = link("/accept-invitation", delivery.token());
        try {
            send(delivery.email(), "Your invitation to Northline Inventory", """
                You've been invited to join %s on Northline Inventory.

                Open this link to set up your account:
                %s

                The link expires after 48 hours. If you weren't expecting this invitation,
                you can ignore this email.
                """.formatted(delivery.organizationName(), link));
        } catch (MailException exception) {
            LOGGER.warn("Invitation email delivery failed ({})", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Email delivery failed. Submit the invitation again to send a fresh link.");
        }
    }

    boolean available() {
        return mail.getIfAvailable() != null && !from.isBlank() && validBaseUrl();
    }

    String link(String path, String token) {
        return baseUrl.replaceFirst("/$", "") + path + "#" + token;
    }

    void send(String recipient, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(text);
        mail.getObject().send(message);
    }

    private boolean validBaseUrl() {
        try {
            URI uri = URI.create(baseUrl);
            if (uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null
                    || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
                return false;
            }
            return "https".equalsIgnoreCase(uri.getScheme())
                    || ("http".equalsIgnoreCase(uri.getScheme())
                        && Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost()));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
