package com.manzilflow.ondemand.service;

import java.util.List;

import com.manzilflow.driver.entity.Driver;
import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.notification.template.EmailTemplates;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Emails and in-app alerts for ManzilFlow Go order updates: the customer
 * (in-app plus email), the assigned/replaced drivers (in-app plus email),
 * online drivers who could take a new open request (in-app, so the job
 * board popup has a trigger) and the super admin (email). Never throws
 * into the order action for email; in-app rows are written in the caller's
 * transaction like every other in-app notification.
 */
@Service
public class GoNotifier {

    private final ApplicationEventPublisher publisher;
    private final InAppNotificationService inApp;
    private final UserRepository users;
    private final String adminEmail;
    private final String frontendUrl;
    private final GoEventHub hub;

    public GoNotifier(ApplicationEventPublisher publisher, InAppNotificationService inApp,
                      UserRepository users,
                      @Value("${app.platform.admin-email:}") String adminEmail,
                      @Value("${app.frontend-url:}") String frontendUrl,
                      GoEventHub hub) {
        this.hub = hub;
        this.publisher = publisher;
        this.inApp = inApp;
        this.users = users;
        this.adminEmail = adminEmail == null ? "" : adminEmail.trim();
        this.frontendUrl = frontendUrl.endsWith("/")
                ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    public void newOrder(GoOrder order) {
        hub.changed();
        email("go-new-order", adminEmail, "New Go order #" + order.getId(), "New Go order",
                "Order #" + order.getId() + " from " + order.getPickupAddress() + " to "
                        + order.getDropAddress() + " is waiting for a driver.",
                "Open platform console", frontendUrl + "/platform");
    }

    /** In-app alert to each driver who could accept this open request now. */
    public void newOrderAvailable(GoOrder order, List<Driver> eligibleDrivers) {
        for (Driver driver : eligibleDrivers) {
            users.findByDriver(driver).ifPresent(user ->
                    inApp.notifyUser(user, "New Go delivery request",
                            "Order #" + order.getId() + ": pickup at " + order.getPickupAddress()
                                    + ", drop at " + order.getDropAddress()
                                    + ". Open the job board to accept it.",
                            "GO_ORDER", order.getId()));
        }
    }

    public void assigned(GoOrder order, Driver driver) {
        hub.changed();
        String driverName = driver.getFirstName() + " " + driver.getLastName();
        toCustomer(order, "Driver assigned to your delivery",
                driverName + " (" + driver.getPhoneNumber() + ") is on the way to pick up order #"
                        + order.getId() + ".");
        notifyDriver("go-job-assigned", driver, order, "New Go job",
                "Pickup at " + order.getPickupAddress() + ", drop at " + order.getDropAddress() + ".",
                "New Go job #" + order.getId(),
                "Pickup at " + order.getPickupAddress() + " and drop at " + order.getDropAddress()
                        + ". Open Go jobs to start.");
    }

    /**
     * A super-admin reassignment: the previous driver is told the job is no
     * longer theirs, the new driver gets pickup-aware instructions, and the
     * customer is told their driver changed (and, after pickup, that a new
     * delivery code is in the app).
     */
    public void reassigned(GoOrder order, Driver previousDriver, Driver newDriver,
                           GoStatus previousStatus) {
        hub.changed();
        boolean alreadyPickedUp = previousStatus == GoStatus.PICKED_UP;
        if (previousDriver != null) {
            notifyDriver("go-job-reassigned", previousDriver, order, "Go job reassigned",
                    "Order #" + order.getId() + " has been reassigned and is no longer yours."
                            + (alreadyPickedUp
                                    ? " Please hand the parcel over as arranged by support."
                                    : ""),
                    "Go job #" + order.getId() + " reassigned",
                    "Order #" + order.getId() + " has been reassigned to another driver"
                            + " and is no longer yours."
                            + (alreadyPickedUp
                                    ? " Please hand the parcel over as arranged by support."
                                    : ""));
        }
        notifyDriver("go-job-assigned", newDriver, order, "New Go job",
                alreadyPickedUp
                        ? "Order #" + order.getId() + " was already picked up and has been"
                                + " reassigned to you. Collect the parcel, then confirm"
                                + " pickup in the app before dropping at "
                                + order.getDropAddress() + "."
                        : "Pickup at " + order.getPickupAddress() + ", drop at "
                                + order.getDropAddress() + ".",
                "New Go job #" + order.getId(),
                alreadyPickedUp
                        ? "Order #" + order.getId() + " was already picked up and has been"
                                + " reassigned to you. Collect the parcel, then confirm"
                                + " pickup in the app before dropping at "
                                + order.getDropAddress() + ". Open Go jobs to start."
                        : "Pickup at " + order.getPickupAddress() + " and drop at "
                                + order.getDropAddress() + ". Open Go jobs to start.");
        String driverName = newDriver.getFirstName() + " " + newDriver.getLastName();
        toCustomer(order, "Your driver has changed",
                driverName + " (" + newDriver.getPhoneNumber() + ") will now handle order #"
                        + order.getId() + "."
                        + (alreadyPickedUp
                                ? " A new delivery code is shown in the app; please share"
                                        + " only the new code with the driver."
                                : ""));
    }

    public void licenceExpiring(Driver driver, long days) {
        String message = days <= 0
                ? "Your driving licence has expired, so you cannot take Go jobs until you upload a renewed one."
                : "Your driving licence expires in " + days + " day" + (days == 1 ? "" : "s") + ". Renew it to keep receiving Go jobs.";
        users.findByDriver(driver).ifPresent(user -> {
            inApp.notifyUser(user, "Licence reminder", message, "GO_DRIVER", driver.getId());
            email("go-licence", user.getEmail(), "Licence reminder", "Licence reminder", message,
                    "Open the driver app", frontendUrl);
        });
    }

    public void released() {
        hub.changed();
    }

    public void pickedUp(GoOrder order) {
        hub.changed();
        toCustomer(order, "Your parcel was picked up",
                "Order #" + order.getId() + " is now on the way to " + order.getDropAddress() + ".");
    }

    public void delivered(GoOrder order) {
        hub.changed();
        toCustomer(order, "Delivered",
                "Order #" + order.getId() + " was delivered. Please rate your driver in the app.");
    }

    public void cancelled(GoOrder order, boolean byCustomer) {
        hub.changed();
        if (order.getDriver() != null) {
            users.findByDriver(order.getDriver()).ifPresent(user ->
                    inApp.notifyUser(user, "Go job cancelled",
                            "Order #" + order.getId() + " was cancelled.", "GO_ORDER", order.getId()));
        }
        if (byCustomer) {
            // The customer did this themselves, so an in-app record is
            // enough for them; support still gets the email.
            inApp.notifyCustomer(order.getCustomer(), "Your order was cancelled",
                    "Order #" + order.getId() + " was cancelled. " + order.getCancelReason(),
                    "GO_ORDER", order.getId());
            email("go-cancelled", adminEmail, "Go order #" + order.getId() + " cancelled",
                    "Order cancelled", "The customer cancelled order #" + order.getId() + ".", null, null);
        } else {
            toCustomer(order, "Your order was cancelled",
                    "Order #" + order.getId() + " was cancelled by support. " + order.getCancelReason());
        }
    }

    /** Customer updates go to the in-app inbox as well as email. */
    private void toCustomer(GoOrder order, String heading, String message) {
        inApp.notifyCustomer(order.getCustomer(), heading, message, "GO_ORDER", order.getId());
        email("go-update", order.getCustomer().getEmail(), heading, heading, message,
                "Track your order", frontendUrl + "/customer");
    }

    private void notifyDriver(String emailType, Driver driver, GoOrder order, String title,
                              String inAppMessage,
                              String emailSubject, String emailMessage) {
        users.findByDriver(driver).ifPresent(user -> {
            inApp.notifyUser(user, title, inAppMessage, "GO_ORDER", order.getId());
            email(emailType, user.getEmail(), emailSubject, title, emailMessage,
                    "Open Go jobs", frontendUrl + "/");
        });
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
