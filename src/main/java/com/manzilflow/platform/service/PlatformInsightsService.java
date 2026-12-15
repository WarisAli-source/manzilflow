package com.manzilflow.platform.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.company.entity.Company;
import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.platform.entity.*;
import com.manzilflow.platform.repository.*;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.repository.VehicleRepository;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformInsightsService {

    public record DayCount(LocalDate day, long count) {}
    public record NamedCount(String name, long count) {}
    public record Analytics(long companies, long users, long drivers, long vehicles,
                            long customers, long shipments, long delivered, double deliveredRate,
                            List<NamedCount> statuses, List<DayCount> daily,
                            List<NamedCount> topCompanies, List<NamedCount> signups) {}
    public record AuditView(Long id, String actor, String action, Long companyId, String detail,
                            Instant at) {}
    public record AnnouncementView(Long id, String message, String severity, boolean active,
                                   Instant expiresAt, Instant createdAt) {}
    public record PaymentView(Long id, Long companyId, String companyName, BigDecimal amount,
                              int months, LocalDate paidOn, String method, String reference) {}

    private final EntityManager em;
    private final CompanyRepository companies;
    private final UserRepository users;
    private final DriverRepository drivers;
    private final VehicleRepository vehicles;
    private final CustomerRepository customers;
    private final ShipmentRepository shipments;
    private final PlatformAuditLogRepository audits;
    private final AnnouncementRepository announcements;
    private final SubscriptionPaymentRepository payments;

    public PlatformInsightsService(EntityManager em, CompanyRepository companies,
                                   UserRepository users, DriverRepository drivers,
                                   VehicleRepository vehicles, CustomerRepository customers,
                                   ShipmentRepository shipments, PlatformAuditLogRepository audits,
                                   AnnouncementRepository announcements,
                                   SubscriptionPaymentRepository payments) {
        this.em = em;
        this.companies = companies;
        this.users = users;
        this.drivers = drivers;
        this.vehicles = vehicles;
        this.customers = customers;
        this.shipments = shipments;
        this.audits = audits;
        this.announcements = announcements;
        this.payments = payments;
    }

    public void audit(String action, Long companyId, String detail) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        PlatformAuditLog log = new PlatformAuditLog();
        log.setActor(auth == null ? "system" : auth.getName());
        log.setAction(action);
        log.setCompanyId(companyId);
        log.setDetail(detail == null ? null : detail.substring(0, Math.min(detail.length(), 500)));
        audits.save(log);
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Analytics analytics() {
        List<Object[]> statusRows = em.createQuery(
                "select s.status, count(s) from Shipment s group by s.status").getResultList();
        List<NamedCount> statuses = statusRows.stream()
                .map(r -> new NamedCount(String.valueOf(r[0]), (Long) r[1])).toList();
        long total = statuses.stream().mapToLong(NamedCount::count).sum();
        long delivered = statuses.stream().filter(s -> s.name().equals("DELIVERED"))
                .mapToLong(NamedCount::count).sum();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant since = today.minusDays(29).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<Instant> created = em.createQuery(
                "select s.createdAt from Shipment s where s.createdAt >= :since")
                .setParameter("since", since).getResultList();
        Map<LocalDate, Long> byDay = created.stream().collect(Collectors.groupingBy(
                i -> i.atZone(ZoneOffset.UTC).toLocalDate(), Collectors.counting()));
        List<DayCount> daily = new ArrayList<>();
        for (int i = 29; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            daily.add(new DayCount(day, byDay.getOrDefault(day, 0L)));
        }

        List<Object[]> topRows = em.createQuery(
                "select s.company.name, count(s) from Shipment s group by s.company.name "
                        + "order by count(s) desc").setMaxResults(5).getResultList();
        List<NamedCount> top = topRows.stream()
                .map(r -> new NamedCount((String) r[0], (Long) r[1])).toList();

        Map<String, Long> signups = new TreeMap<>();
        companies.findAll().forEach(c -> signups.merge(
                c.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate().toString().substring(0, 7),
                1L, Long::sum));
        List<NamedCount> signupList = signups.entrySet().stream()
                .map(e -> new NamedCount(e.getKey(), e.getValue())).toList();
        return new Analytics(companies.count(), users.count(), drivers.count(), vehicles.count(),
                customers.count(), total, delivered, total == 0 ? 0 : (double) delivered / total,
                statuses, daily, top, signupList);
    }

    @Transactional(readOnly = true)
    public List<AuditView> auditLog(Long companyId) {
        return (companyId == null ? audits.findTop200ByOrderByCreatedAtDesc()
                : audits.findTop100ByCompanyIdOrderByCreatedAtDesc(companyId)).stream()
                .map(a -> new AuditView(a.getId(), a.getActor(), a.getAction(), a.getCompanyId(),
                        a.getDetail(), a.getCreatedAt())).toList();
    }

    // ---- billing ----
    @Transactional
    public PaymentView recordPayment(Long companyId, BigDecimal amount, int months, String method,
                                     String reference) {
        Company company = companies.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));
        if (amount == null || amount.signum() <= 0 || months < 1 || months > 36) {
            throw new IllegalArgumentException("Enter an amount and 1 to 36 months");
        }
        SubscriptionPayment payment = new SubscriptionPayment();
        payment.setCompany(company);
        payment.setAmount(amount);
        payment.setMonths(months);
        payment.setPaidOn(LocalDate.now(ZoneOffset.UTC));
        payment.setMethod(method == null || method.isBlank() ? "MANUAL" : method.trim());
        payment.setReference(reference == null || reference.isBlank() ? null : reference.trim());
        payments.save(payment);
        LocalDate base = company.getPlanPaidUntil() != null
                && company.getPlanPaidUntil().isAfter(payment.getPaidOn())
                ? company.getPlanPaidUntil() : payment.getPaidOn();
        company.setPlanPaidUntil(base.plusMonths(months));
        audit("PAYMENT_RECORDED", companyId, amount + " for " + months + " month(s)");
        return view(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentView> payments() {
        return payments.findTop200ByOrderByPaidOnDescIdDesc().stream().map(this::view).toList();
    }

    private PaymentView view(SubscriptionPayment p) {
        return new PaymentView(p.getId(), p.getCompany().getId(), p.getCompany().getName(),
                p.getAmount(), p.getMonths(), p.getPaidOn(), p.getMethod(), p.getReference());
    }

    // ---- announcements ----
    @Transactional(readOnly = true)
    public List<AnnouncementView> allAnnouncements() {
        return announcements.findAllByOrderByCreatedAtDesc().stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public List<AnnouncementView> activeAnnouncements() {
        Instant now = Instant.now();
        return announcements.findAllByActiveTrueOrderByCreatedAtDesc().stream()
                .filter(a -> a.getExpiresAt() == null || a.getExpiresAt().isAfter(now))
                .map(this::view).toList();
    }

    @Transactional
    public AnnouncementView announce(String message, String severity, Integer days) {
        if (message == null || message.isBlank() || message.length() > 500) {
            throw new IllegalArgumentException("Write a message up to 500 characters");
        }
        String level = severity == null ? "INFO" : severity.toUpperCase(Locale.ROOT);
        if (!Set.of("INFO", "WARNING").contains(level)) {
            throw new IllegalArgumentException("Severity must be INFO or WARNING");
        }
        Announcement announcement = new Announcement();
        announcement.setMessage(message.trim());
        announcement.setSeverity(level);
        if (days != null && days > 0) {
            announcement.setExpiresAt(Instant.now().plusSeconds(days * 86400L));
        }
        announcements.save(announcement);
        audit("ANNOUNCEMENT_POSTED", null, message);
        return view(announcement);
    }

    @Transactional
    public AnnouncementView setAnnouncementActive(Long id, boolean active) {
        Announcement announcement = announcements.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
        announcement.setActive(active);
        return view(announcement);
    }

    private AnnouncementView view(Announcement a) {
        return new AnnouncementView(a.getId(), a.getMessage(), a.getSeverity(), a.isActive(),
                a.getExpiresAt(), a.getCreatedAt());
    }
}
