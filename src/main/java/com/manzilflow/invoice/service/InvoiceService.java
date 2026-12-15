package com.manzilflow.invoice.service;


import java.io.IOException;

import com.manzilflow.document.exception.DocumentStorageException;
import com.manzilflow.document.service.DocumentStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.manzilflow.invoice.dto.request.CreateInvoiceRequest;
import com.manzilflow.invoice.dto.request.RecordPaymentRequest;
import com.manzilflow.invoice.dto.request.UpdatePaymentStatusRequest;
import com.manzilflow.invoice.dto.response.InvoiceResponse;
import com.manzilflow.invoice.dto.response.PaymentReceiptResponse;
import com.manzilflow.invoice.dto.response.InvoiceAuditHistoryResponse;
import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.entity.InvoiceAuditHistory;
import com.manzilflow.invoice.entity.InvoicePayment;
import com.manzilflow.invoice.entity.PaymentMethod;
import com.manzilflow.invoice.entity.PaymentStatus;
import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.invoice.repository.InvoiceAuditHistoryRepository;
import com.manzilflow.invoice.repository.InvoicePaymentRepository;
import com.manzilflow.invoice.repository.InvoiceRepository;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.common.exception.DataConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.manzilflow.company.entity.Company;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvoiceService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceService.class);

    private final InvoiceRepository invoiceRepository;
    private final InvoicePaymentRepository paymentRepository;
    private final InvoiceAuditHistoryRepository auditRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final InvoiceNumberGenerator invoiceNumberGenerator;
    private final BigDecimal defaultTaxRate;
    private final String defaultCurrency;
    private final int defaultPaymentTermsDays;
    private final ApplicationEventPublisher eventPublisher;
    private final DocumentStorage storage;
    private final InvoicePdfRenderer pdfRenderer;

    public InvoiceService(InvoiceRepository invoiceRepository,
                          InvoicePaymentRepository paymentRepository,
                          InvoiceAuditHistoryRepository auditRepository,
                          ShipmentRepository shipmentRepository,
                          UserRepository userRepository,
                          InvoiceNumberGenerator invoiceNumberGenerator,
                          @Value("${app.invoice.default-tax-rate:0}") BigDecimal defaultTaxRate,
                          @Value("${app.invoice.default-currency:USD}") String defaultCurrency,
                          @Value("${app.invoice.default-payment-terms-days:30}")
                          int defaultPaymentTermsDays,
                          ApplicationEventPublisher eventPublisher,
                          DocumentStorage storage,
                          InvoicePdfRenderer pdfRenderer) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.auditRepository = auditRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
        this.invoiceNumberGenerator = invoiceNumberGenerator;
        this.defaultTaxRate = defaultTaxRate;
        this.defaultCurrency = defaultCurrency;
        this.defaultPaymentTermsDays = defaultPaymentTermsDays;
        this.eventPublisher = eventPublisher;
        this.storage = storage;
        this.pdfRenderer = pdfRenderer;
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> list(Authentication authentication) {
        return invoiceRepository.findAllByCompanyOrderByCreatedAtDesc(
                        currentCompany(authentication)).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(Authentication authentication, Long id) {
        return toResponse(findInvoice(id, currentCompany(authentication)));
    }

    @Transactional
    public InvoiceResponse create(Authentication authentication,
                                  CreateInvoiceRequest request) {
        User user = currentUser(authentication);
        Company company = user.getCompany();
        Shipment shipment = shipmentRepository.findByIdAndCompany(request.shipmentId(), company)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (shipment.getStatus() == ShipmentStatus.CANCELLED) {
            throw new IllegalArgumentException("Cannot invoice a cancelled shipment");
        }
        if (invoiceRepository.existsByShipmentAndCompany(shipment, company)) {
            throw new DataConflictException("Shipment already has an invoice");
        }

        BigDecimal taxRate = request.taxRate();
        BigDecimal tax;
        if (taxRate != null) {
            validateTaxRate(taxRate);
            tax = request.amount().multiply(taxRate).divide(
                    BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        } else if (request.tax() != null) {
            tax = request.tax();
        } else {
            taxRate = defaultTaxRate;
            validateTaxRate(taxRate);
            tax = request.amount().multiply(taxRate).divide(
                    BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        BigDecimal total = request.amount().add(tax);
        try {
            total = total.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Invoice amounts may have at most 2 decimals");
        }
        if (total.precision() > 12) {
            throw new IllegalArgumentException("Invoice total exceeds supported amount");
        }

        int paymentTermsDays = request.paymentTermsDays() == null
                ? defaultPaymentTermsDays : request.paymentTermsDays();
        if (paymentTermsDays < 0 || paymentTermsDays > 365) {
            throw new IllegalArgumentException("Payment terms must be between 0 and 365 days");
        }
        LocalDate dueDate = request.dueDate() == null
                ? request.invoiceDate().plusDays(paymentTermsDays) : request.dueDate();
        if (dueDate.isBefore(request.invoiceDate())) {
            throw new IllegalArgumentException("Invoice due date cannot be before invoice date");
        }
        if (request.dueDate() != null && request.paymentTermsDays() != null
                && !request.dueDate().equals(request.invoiceDate().plusDays(paymentTermsDays))) {
            throw new IllegalArgumentException(
                    "Due date must match invoice date plus payment terms");
        }
        if (request.dueDate() != null && request.paymentTermsDays() == null) {
            paymentTermsDays = Math.toIntExact(
                    java.time.temporal.ChronoUnit.DAYS.between(request.invoiceDate(), dueDate));
            if (paymentTermsDays > 365) {
                throw new IllegalArgumentException("Payment terms cannot exceed 365 days");
            }
        }
        String currencyCode = request.currencyCode() == null || request.currencyCode().isBlank()
                ? defaultCurrency.toUpperCase(java.util.Locale.ROOT)
                : request.currencyCode().toUpperCase(java.util.Locale.ROOT);
        if (!currencyCode.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Currency code must be a 3-letter ISO code");
        }
        try {
            java.util.Currency.getInstance(currencyCode);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO currency code");
        }

        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(invoiceNumberGenerator.next());
        invoice.setCompany(company);
        invoice.setShipment(shipment);
        invoice.setInvoiceDate(request.invoiceDate());
        invoice.setDueDate(dueDate);
        invoice.setPaymentTermsDays(paymentTermsDays);
        invoice.setCurrencyCode(currencyCode);
        invoice.setTaxRate(taxRate == null
                ? null : taxRate.setScale(2, RoundingMode.HALF_UP));
        invoice.setAmount(request.amount().setScale(2, RoundingMode.UNNECESSARY));
        invoice.setTax(tax.setScale(2, RoundingMode.HALF_UP));
        invoice.setTotalAmount(total);
        invoice.setPaymentStatus(PaymentStatus.PENDING);
        invoice = invoiceRepository.save(invoice);
        recordAudit(invoice, user, "CREATED", null, PaymentStatus.PENDING, null);
        storePdf(invoice);
        return toResponse(invoice);
    }

    @Transactional
    public InvoiceResponse updatePaymentStatus(Authentication authentication, Long id,
                                               UpdatePaymentStatusRequest request) {
        User user = currentUser(authentication);
        Invoice invoice = findInvoice(id, user.getCompany());
        PaymentStatus oldStatus = invoice.getPaymentStatus();
        if (request.status() == PaymentStatus.PAID
                && oldStatus != PaymentStatus.PAID) {
            BigDecimal paid = paymentRepository.sumAmountByInvoice(invoice);
            BigDecimal outstanding = invoice.getTotalAmount().subtract(paid);
            if (outstanding.signum() > 0) {
                recordPayment(invoice, user, outstanding, LocalDate.now(ZoneOffset.UTC),
                        PaymentMethod.MANUAL, "Marked paid through status endpoint");
            }
            invoice.setPaymentStatus(PaymentStatus.PAID);
            invoice = invoiceRepository.save(invoice);
            recordAudit(invoice, user, "STATUS_UPDATED", oldStatus,
                    PaymentStatus.PAID, null);
            storePdf(invoice);
            return toResponse(invoice);
        }
        if ((request.status() != PaymentStatus.OVERDUE
                || oldStatus == PaymentStatus.PAID || oldStatus == PaymentStatus.OVERDUE)
                || (oldStatus != PaymentStatus.PENDING
                && oldStatus != PaymentStatus.PARTIALLY_PAID)) {
            throw new IllegalArgumentException("Invalid payment status transition from "
                    + oldStatus + " to " + request.status());
        }
        invoice.setPaymentStatus(request.status());
        invoice = invoiceRepository.save(invoice);
        recordAudit(invoice, user, "STATUS_UPDATED", oldStatus, request.status(), null);
        storePdf(invoice);
        return toResponse(invoice);
    }

    @Transactional
    public PaymentReceiptResponse recordPayment(Authentication authentication, Long invoiceId,
                                                RecordPaymentRequest request) {
        User user = currentUser(authentication);
        Invoice invoice = findInvoice(invoiceId, user.getCompany());
        if (invoice.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalArgumentException("Invoice is already paid");
        }
        BigDecimal paid = paymentRepository.sumAmountByInvoice(invoice);
        BigDecimal outstanding = invoice.getTotalAmount().subtract(paid);
        if (request.amount().compareTo(outstanding) > 0) {
            throw new IllegalArgumentException("Payment exceeds the outstanding invoice balance");
        }
        PaymentStatus oldStatus = invoice.getPaymentStatus();
        InvoicePayment payment = recordPayment(invoice, user, request.amount(),
                request.paymentDate(), request.paymentMethod(), request.reference());
        BigDecimal totalPaid = paid.add(payment.getAmount());
        PaymentStatus newStatus = totalPaid.compareTo(invoice.getTotalAmount()) >= 0
                ? PaymentStatus.PAID
                : invoice.getDueDate().isBefore(LocalDate.now(ZoneOffset.UTC))
                ? PaymentStatus.OVERDUE : PaymentStatus.PARTIALLY_PAID;
        invoice.setPaymentStatus(newStatus);
        invoiceRepository.save(invoice);
        recordAudit(invoice, user, "PAYMENT_RECORDED", oldStatus, newStatus,
                payment.getReceiptNumber());
        storePdf(invoice);
        return PaymentReceiptResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentReceiptResponse> payments(Authentication authentication, Long invoiceId) {
        Invoice invoice = findInvoice(invoiceId, currentCompany(authentication));
        return paymentRepository.findAllByInvoiceOrderByPaymentDateAscIdAsc(invoice).stream()
                .map(PaymentReceiptResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InvoiceAuditHistoryResponse> auditHistory(Authentication authentication,
                                                         Long invoiceId) {
        Invoice invoice = findInvoice(invoiceId, currentCompany(authentication));
        return auditRepository.findAllByInvoiceOrderByChangedAtDescIdDesc(invoice).stream()
                .map(InvoiceAuditHistoryResponse::from).toList();
    }

    @Transactional
    public int markOverdueInvoices(LocalDate today) {
        List<Invoice> invoices = invoiceRepository.findAllByPaymentStatusInAndDueDateBefore(
                List.of(PaymentStatus.PENDING, PaymentStatus.PARTIALLY_PAID), today);
        for (Invoice invoice : invoices) {
            PaymentStatus oldStatus = invoice.getPaymentStatus();
            invoice.setPaymentStatus(PaymentStatus.OVERDUE);
            invoiceRepository.save(invoice);
            recordAudit(invoice, null, "SYSTEM_MARKED_OVERDUE", oldStatus,
                    PaymentStatus.OVERDUE, null);
            storePdf(invoice);
            publishInvoiceNotification(invoice, "invoice-overdue-" + invoice.getId()
                            + "-" + invoice.getDueDate(),
                    "Invoice overdue", "Invoice " + invoice.getInvoiceNumber()
                            + " is overdue. Please arrange payment.");
        }
        return invoices.size();
    }

    @Transactional(readOnly = true)
    public void publishDueReminders(LocalDate dueDate) {
        invoiceRepository.findAllByPaymentStatusInAndDueDateBetween(
                        List.of(PaymentStatus.PENDING, PaymentStatus.PARTIALLY_PAID),
                        dueDate, dueDate)
                .forEach(invoice -> publishInvoiceNotification(
                        invoice, "invoice-due-" + invoice.getId() + "-" + invoice.getDueDate(),
                        "Invoice payment due soon", "Invoice " + invoice.getInvoiceNumber()
                                + " is due on " + invoice.getDueDate() + "."));
    }

    /** Serves the copy kept in file storage, rebuilding it when it is missing. */
    @Transactional
    public InvoicePdf pdf(Authentication authentication, Long id) {
        Invoice invoice = findInvoice(id, currentCompany(authentication));
        String fileName = invoice.getInvoiceNumber() + ".pdf";
        if (invoice.getPdfStorageName() != null) {
            try {
                return new InvoicePdf(fileName, storage.load(invoice.getCompany().getId(),
                        invoice.getPdfStorageName()).getContentAsByteArray());
            } catch (DocumentStorageException | IOException exception) {
                log.warn("event=invoice.pdf.load_failed invoiceId={}", invoice.getId(), exception);
            }
        }
        return new InvoicePdf(fileName, storePdf(invoice));
    }

    /* A storage outage must not block billing; the PDF is rebuilt on the next download. */
    private byte[] storePdf(Invoice invoice) {
        byte[] logo = null;
        if (invoice.getCompany().getLogoStorageName() != null) {
            try {
                logo = storage.load(invoice.getCompany().getId(),
                        invoice.getCompany().getLogoStorageName()).getContentAsByteArray();
            } catch (DocumentStorageException | IOException exception) {
                log.warn("event=invoice.logo.unavailable invoiceId={}", invoice.getId());
            }
        }
        byte[] content = pdfRenderer.render(
                invoice, paymentRepository.sumAmountByInvoice(invoice), logo);
        Long companyId = invoice.getCompany().getId();
        String previous = invoice.getPdfStorageName();
        try {
            invoice.setPdfStorageName(storage.store(companyId, ".pdf", content));
        } catch (DocumentStorageException exception) {
            log.warn("event=invoice.pdf.store_failed invoiceId={}", invoice.getId(), exception);
            invoice.setPdfStorageName(null);
        }
        invoiceRepository.save(invoice);
        if (previous != null) {
            try {
                storage.delete(companyId, previous);
            } catch (DocumentStorageException exception) {
                log.warn("event=invoice.pdf.cleanup_failed invoiceId={}",
                        invoice.getId(), exception);
            }
        }
        return content;
    }

    public record InvoicePdf(String fileName, byte[] content) {}

    private Company currentCompany(Authentication authentication) {
        return currentUser(authentication).getCompany();
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private Invoice findInvoice(Long id, Company company) {
        return invoiceRepository.findByIdAndCompany(id, company)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice not found"));
    }

    private InvoiceResponse toResponse(Invoice invoice) {
        return InvoiceResponse.from(invoice, paymentRepository.sumAmountByInvoice(invoice));
    }

    private InvoicePayment recordPayment(Invoice invoice, User actor, BigDecimal amount,
                                         LocalDate paymentDate, PaymentMethod method,
                                         String reference) {
        InvoicePayment payment = new InvoicePayment();
        payment.setInvoice(invoice);
        payment.setReceiptNumber("RCP-" + UUID.randomUUID());
        payment.setAmount(amount.setScale(2, RoundingMode.UNNECESSARY));
        payment.setPaymentDate(paymentDate);
        payment.setPaymentMethod(method.name());
        payment.setReference(reference == null || reference.isBlank()
                ? null : reference.trim());
        payment.setActor(actor);
        return paymentRepository.save(payment);
    }

    private void recordAudit(Invoice invoice, User actor, String action,
                             PaymentStatus oldStatus, PaymentStatus newStatus, String details) {
        InvoiceAuditHistory audit = new InvoiceAuditHistory();
        audit.setInvoice(invoice);
        audit.setActor(actor);
        audit.setAction(action);
        audit.setOldStatus(oldStatus == null ? null : oldStatus.name());
        audit.setNewStatus(newStatus == null ? null : newStatus.name());
        audit.setDetails(details);
        audit.setChangedAt(Instant.now());
        auditRepository.save(audit);
    }

    private void publishInvoiceNotification(Invoice invoice, String eventKey,
                                            String subject, String message) {
        eventPublisher.publishEvent(new NotificationRequestedEvent(
                eventKey,
                invoice.getShipment().getCustomerEmail(),
                invoice.getShipment().getCustomerPhone(),
                subject,
                message,
                "INVOICE",
                invoice.getId()));
    }

    private void validateTaxRate(BigDecimal taxRate) {
        if (taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Tax rate must be between 0 and 100 percent");
        }
    }
}
