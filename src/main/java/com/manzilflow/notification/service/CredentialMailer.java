package com.manzilflow.notification.service;

import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import com.manzilflow.notification.template.EmailTemplates;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/** Publishes the branded welcome / reset / invitation emails (sent after the transaction commits). */
@Service
public class CredentialMailer {

    private final ApplicationEventPublisher publisher;
    private final String frontendUrl;

    public CredentialMailer(ApplicationEventPublisher publisher,
                            @Value("${app.frontend-url:}") String frontendUrl) {
        this.publisher = publisher;
        this.frontendUrl = frontendUrl.endsWith("/")
                ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    public void welcome(String name, String company, String role, String email, String password) {
        send("staff-welcome", email, EmailTemplates.welcome(
                name, company, role, email, password, frontendUrl + "/"));
    }

    public void passwordReset(String name, String email, String password) {
        send("password-reset", email,
                EmailTemplates.passwordReset(name, email, password, frontendUrl + "/"));
    }

    public void shipmentInvitation(String to, String company, String shipmentNumber, String code) {
        send("shipment-invitation-email", to, EmailTemplates.shipmentInvitation(
                company, shipmentNumber, code, frontendUrl + "/customer"));
    }

    private void send(String type, String to, EmailTemplates.Mail mail) {
        if (to == null || to.isBlank()) {
            return;
        }
        publisher.publishEvent(new HtmlEmailRequestedEvent(
                type, to, mail.subject(), mail.html(), mail.text()));
    }
}
