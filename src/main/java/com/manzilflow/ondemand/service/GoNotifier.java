package com.manzilflow.ondemand.service;

import com.manzilflow.driver.entity.Driver;
import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.notification.template.EmailTemplates;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/** Emails (and in-app alerts for drivers) for ManzilFlow Go order updates. Never throws. */
@Service
public class GoNotifier {

    private final ApplicationEventPublisher publisher;
    private final InAppNotificationService inApp;
    private final UserRepository users;
    private final String adminEmail;
    private final String frontendUrl;
    private final String goUrl;

    public GoNotifier(ApplicationEventPublisher publisher, InAppNotificationService inApp,
                      UserRepository users,
                      @Value("${app.platform.admin-email:}") String adminEmail,
                      @Value("${app.frontend-url:}") String frontendUrl,
                      @Value("${app.go-frontend-url:}") String goFrontendUrl) {
        this.publisher = publisher;
        this.inApp = inApp;
        this.users = users;
        this.adminEmail = adminEmail == null ? "" : adminEmail.trim();
        this.frontendUrl = frontendUrl.endsWith("/")
                ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        String go = goFrontendUrl == null ? "" : goFrontendUrl.trim();
        this.goUrl = go.isEmpty() ? null : (go.endsWith("/") ? go.substring(0, go.length() - 1) : go);
    }

    public void newOrder(GoOrder order) {
        email("go-new-order", adminEmail, "New Go order #" + order.getId(), "New Go order",
                "Order #" + order.getId() + " from " + order.getPickupAddress() + " to "
                        + order.getDropAddress() + " is waiting for a driver.",
                "Open platform console", frontendUrl + "/platform");
    }

    public void assigned(GoOrder order, Driver driver) {
        String driverName = driver.getFirstName() + " " + driver.getLastName();
        toCustomer(order, "Driver assigned to your delivery",
                driverName + " (" + driver.getPhoneNumber() + ") is on the way to pick up order #"
                        + order.getId() + ".");
        users.findByDriver(driver).ifPresent(user -> {
            inApp.notifyUser(user, "New Go job",
                    "Pickup at " + order.getPickupAddress() + ", drop at " + order.getDropAddress() + ".",
                    "GO_ORDER", order.getId());
            email("go-job-assigned", user.getEmail(), "New Go job #" + order.getId(), "New Go job",
                    "Pickup at " + order.getPickupAddress() + " and drop at " + order.getDropAddress()
                            + ". Open Go jobs to start.", "Open Go jobs", goUrl != null ? goUrl + "/driver" : frontendUrl + "/");
        });
    }

    public void pickedUp(GoOrder order) {
        toCustomer(order, "Your parcel was picked up",
                "Order #" + order.getId() + " is now on the way to " + order.getDropAddress() + ".");
    }

    public void delivered(GoOrder order) {
        toCustomer(order, "Delivered",
                "Order #" + order.getId() + " was delivered. Please rate your driver in the app.");
    }

    public void cancelled(GoOrder order, boolean byCustomer) {
        if (order.getDriver() != null) {
            users.findByDriver(order.getDriver()).ifPresent(user ->
                    inApp.notifyUser(user, "Go job cancelled",
                            "Order #" + order.getId() + " was cancelled.", "GO_ORDER", order.getId()));
        }
        if (byCustomer) {
            email("go-cancelled", adminEmail, "Go order #" + order.getId() + " cancelled",
                    "Order cancelled", "The customer cancelled order #" + order.getId() + ".", null, null);
        } else {
            toCustomer(order, "Your order was cancelled",
                    "Order #" + order.getId() + " was cancelled by support. " + order.getCancelReason());
        }
    }

    private void toCustomer(GoOrder order, String heading, String message) {
        email("go-update", order.getCustomer().getEmail(), heading, heading, message,
                "Track your order", goUrl != null ? goUrl : frontendUrl + "/customer");
    }

    private void email(String type, String to, String subject, String heading, String message,
                       String button, String url) {
        if (to == null || to.isBlank()) {
            return;
        }
        try {
            var mail = EmailTemplates.notice(subject, heading, message, button, url);
            publisher.publishEvent(new HtmlEmailRequestedEvent(
                    type, to, mail.subject(), mail.html(), mail.text()));
        } catch (RuntimeException ignored) {
            // notifications must never break an order action
        }
    }
}
