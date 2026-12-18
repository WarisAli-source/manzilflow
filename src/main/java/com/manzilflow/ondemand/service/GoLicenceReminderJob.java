package com.manzilflow.ondemand.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;

import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Daily: warns independent Go drivers before their licence lapses and takes expired ones offline. */
@Component
public class GoLicenceReminderJob {

    private static final Set<Long> REMIND_AT_DAYS = Set.of(30L, 7L, 1L, 0L);

    private final DriverRepository drivers;
    private final GoNotifier notifier;

    public GoLicenceReminderJob(DriverRepository drivers, GoNotifier notifier) {
        this.drivers = drivers;
        this.notifier = notifier;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "UTC")
    @Transactional
    public void run() {
        remindAndEnforce(LocalDate.now(ZoneOffset.UTC));
    }

    void remindAndEnforce(LocalDate today) {
        for (Driver driver : drivers.findAll()) {
            if (!driver.isIndependent() || !driver.isActive() || driver.getLicenseExpiryDate() == null) continue;
            long days = ChronoUnit.DAYS.between(today, driver.getLicenseExpiryDate());
            if (days < 0 && driver.isGoOnline()) driver.setGoOnline(false);
            if (REMIND_AT_DAYS.contains(days)) {
                notifier.licenceExpiring(driver, days);
            }
        }
    }
}
