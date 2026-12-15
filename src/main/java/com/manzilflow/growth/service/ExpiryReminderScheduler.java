package com.manzilflow.growth.service;

import java.util.Set;

import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.notification.service.InAppNotificationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tells company staff when a licence or insurance is 30, 7 or 1 days from expiring. */
@Component
public class ExpiryReminderScheduler {

    private static final Set<Long> REMINDER_DAYS = Set.of(30L, 7L, 1L);
    private final CompanyRepository companies;
    private final GrowthService growth;
    private final InAppNotificationService notifications;

    public ExpiryReminderScheduler(CompanyRepository companies, GrowthService growth,
                                   InAppNotificationService notifications) {
        this.companies = companies;
        this.growth = growth;
        this.notifications = notifications;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "UTC")
    public void remind() {
        companies.findAll().stream().filter(c -> c.isActive()).forEach(company ->
                growth.expiries(company, 30).stream()
                        .filter(item -> REMINDER_DAYS.contains(item.daysLeft()))
                        .forEach(item -> notifications.notifyCompanyStaff(company,
                                item.field() + " expiring soon",
                                item.name() + " - " + item.field().toLowerCase() + " expires in "
                                        + item.daysLeft() + " day(s) on " + item.date() + ".",
                                null, null)));
    }
}
