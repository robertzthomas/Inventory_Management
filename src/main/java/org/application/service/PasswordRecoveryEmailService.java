package org.application.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Service
public class PasswordRecoveryEmailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PasswordRecoveryEmailService.class);

    private final PasswordRecoveryService recovery;
    private final InvitationEmailService email;
    private final ThreadPoolExecutor delivery = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), runnable -> {
                Thread thread = new Thread(runnable, "northline-password-email");
                thread.setDaemon(true);
                return thread;
            });

    public PasswordRecoveryEmailService(PasswordRecoveryService recovery, InvitationEmailService email) {
        this.recovery = recovery;
        this.email = email;
    }

    public void requestReset(String address) {
        if (address.isBlank() || address.length() > 255 || !email.available()) {
            return;
        }
        try {
            delivery.execute(() -> deliver(address));
        } catch (RejectedExecutionException exception) {
            LOGGER.warn("Password recovery email queue is full");
        }
    }

    private void deliver(String address) {
        try {
            recovery.issue(address).ifPresent(reset -> email.send(reset.email(),
                    "Reset your Northline Inventory password", """
                    A password reset was requested for your Northline Inventory account.

                    Open this link to set a new password:
                    %s

                    This link expires in 30 minutes. If you didn't request it, you can ignore this email.
                    """.formatted(email.link("/reset-password", reset.token()))));
        } catch (RuntimeException exception) {
            LOGGER.warn("Password recovery email could not be prepared or delivered ({})",
                    exception.getClass().getSimpleName());
        }
    }

    @PreDestroy
    void shutdown() {
        delivery.shutdownNow();
    }
}
