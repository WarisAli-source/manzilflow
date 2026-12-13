package com.manzilflow.invoice.service;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class InvoiceLifecycleScheduler {

    private static final Logger logger = LoggerFactory.getLogger(InvoiceLifecycleScheduler.class);

    private final InvoiceService invoiceService;

    public InvoiceLifecycleScheduler(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "UTC")
    public void markOverdueInvoices() {
        int updated = invoiceService.markOverdueInvoices(LocalDate.now(ZoneOffset.UTC));
        if (updated > 0) {
            logger.info("event=invoices.overdue_marked count={}", updated);
        }
    }

    @Scheduled(cron = "0 10 8 * * *", zone = "UTC")
    public void publishDueReminders() {
        invoiceService.publishDueReminders(LocalDate.now(ZoneOffset.UTC).plusDays(3));
    }
}
