package com.manzilflow.notification.service;

import java.time.Instant;

import com.manzilflow.notification.entity.NotificationDelivery;
import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.notification.repository.NotificationDeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationDeliveryRepository deliveryRepository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final InAppNotificationService inAppNotificationService;
    private final RestClient restClient = RestClient.create();
    private final boolean emailEnabled;
    private final String emailFrom;
    private final boolean smsEnabled;
    private final String twilioAccountSid;
    private final String twilioAuthToken;
    private final String twilioFromNumber;

    public NotificationService(
            NotificationDeliveryRepository deliveryRepository,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            InAppNotificationService inAppNotificationService,
            @Value("${app.notifications.email-enabled:false}") boolean emailEnabled,
            @Value("${app.notifications.email-from:}") String emailFrom,
            @Value("${app.notifications.sms-enabled:false}") boolean smsEnabled,
            @Value("${app.notifications.twilio-account-sid:}") String twilioAccountSid,
            @Value("${app.notifications.twilio-auth-token:}") String twilioAuthToken,
            @Value("${app.notifications.twilio-from-number:}") String twilioFromNumber) {
        this.deliveryRepository = deliveryRepository;
        this.mailSenderProvider = mailSenderProvider;
        this.inAppNotificationService = inAppNotificationService;
        this.emailEnabled = emailEnabled;
        this.emailFrom = emailFrom;
        this.smsEnabled = smsEnabled;
        this.twilioAccountSid = twilioAccountSid;
        this.twilioAuthToken = twilioAuthToken;
        this.twilioFromNumber = twilioFromNumber;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliver(NotificationRequestedEvent event) {
        inAppNotificationService.notifyCustomerByContact(
                event.email(), event.phone(), event.subject(), event.message(),
                event.relatedType(), event.relatedId());
        if (emailEnabled && event.email() != null && !event.email().isBlank()) {
            deliverChannel(event, "EMAIL", event.email(), () -> sendEmail(event));
        }

        if (smsEnabled && event.phone() != null && !event.phone().isBlank()) {
            deliverChannel(event, "SMS", event.phone(), () -> sendSms(event));
        }
    }

    public void deliverSensitiveSms(String phoneNumber, String message) {
        if (!smsEnabled) {
            throw new IllegalStateException("Sensitive SMS delivery is not enabled");
        }
        sendSms(new NotificationRequestedEvent(
                "sensitive-message", null, phoneNumber, "", message));
    }

    public void deliverSensitiveEmail(String email, String message) {
        if (!emailEnabled) {
            throw new IllegalStateException("Sensitive email delivery is not enabled");
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || emailFrom.isBlank()) {
            throw new IllegalStateException("Email provider is enabled but not configured");
        }
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(emailFrom);
        mail.setTo(email);
        mail.setSubject("Your ManzilFlow sign-in code");
        mail.setText(message);
        mailSender.send(mail);
    }

    @Scheduled(fixedDelayString = "${app.notifications.retry-delay-ms:600000}")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void retryFailedDeliveries() {
        for (NotificationDelivery delivery :
                deliveryRepository.findTop50ByStatusAndAttemptsLessThanOrderByUpdatedAtAsc(
                        "FAILED", 5)) {
            if (("EMAIL".equals(delivery.getChannel()) && !emailEnabled)
                    || ("SMS".equals(delivery.getChannel()) && !smsEnabled)) {
                continue;
            }
            NotificationRequestedEvent event = new NotificationRequestedEvent(
                    delivery.getEventKey(),
                    "EMAIL".equals(delivery.getChannel()) ? delivery.getRecipient() : null,
                    "SMS".equals(delivery.getChannel()) ? delivery.getRecipient() : null,
                    delivery.getSubject(),
                    delivery.getMessage());
            deliverChannel(event, delivery.getChannel(), delivery.getRecipient(),
                    () -> sendForChannel(event, delivery.getChannel()));
        }
    }

    private void deliverChannel(NotificationRequestedEvent event, String channel,
                                 String recipient, Runnable sender) {
        NotificationDelivery delivery = deliveryRepository
                .findByEventKeyAndChannel(event.eventKey(), channel)
                .orElseGet(NotificationDelivery::new);
        if ("SENT".equals(delivery.getStatus())) {
            return;
        }
        delivery.setEventKey(event.eventKey());
        delivery.setChannel(channel);
        delivery.setRecipient(recipient);
        delivery.setSubject(event.subject());
        delivery.setMessage(event.message());
        delivery.setAttempts(delivery.getAttempts() + 1);
        try {
            sender.run();
            delivery.setStatus("SENT");
            delivery.setLastError(null);
            logger.info("event=notification.sent eventKey={} channel={}",
                    event.eventKey(), channel);
        } catch (RuntimeException exception) {
            delivery.setStatus("FAILED");
            delivery.setLastError(exception.getClass().getSimpleName());
            logger.error("event=notification.failed eventKey={} channel={} errorType={}",
                    event.eventKey(), channel, exception.getClass().getSimpleName());
        }
        delivery.setUpdatedAt(Instant.now());
        deliveryRepository.save(delivery);
    }

    private void sendForChannel(NotificationRequestedEvent event, String channel) {
        if ("EMAIL".equals(channel)) {
            sendEmail(event);
        } else {
            sendSms(event);
        }
    }

    private void sendEmail(NotificationRequestedEvent event) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || emailFrom.isBlank()) {
            throw new IllegalStateException("Email provider is enabled but not configured");
        }
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(emailFrom);
        mail.setTo(event.email());
        mail.setSubject(event.subject());
        mail.setText(event.message());
        mailSender.send(mail);
    }

    private void sendSms(NotificationRequestedEvent event) {
        if (twilioAccountSid.isBlank() || twilioAuthToken.isBlank()
                || twilioFromNumber.isBlank()) {
            throw new IllegalStateException("SMS provider is enabled but not configured");
        }
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("From", twilioFromNumber);
        form.add("To", event.phone());
        form.add("Body", event.message());
        restClient.post()
                .uri("https://api.twilio.com/2010-04-01/Accounts/{sid}/Messages.json",
                        twilioAccountSid)
                .headers(headers -> headers.setBasicAuth(
                        twilioAccountSid, twilioAuthToken))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .toBodilessEntity();
    }
}
