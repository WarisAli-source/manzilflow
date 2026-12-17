package com.manzilflow.ondemand.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.common.util.PhoneNumbers;
import com.manzilflow.company.entity.Company;
import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.document.service.DocumentFileValidator;
import com.manzilflow.document.service.DocumentStorage;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import com.manzilflow.notification.template.EmailTemplates;
import com.manzilflow.ondemand.dto.GoDriverDtos.*;
import com.manzilflow.ondemand.entity.GoDriverApplication;
import com.manzilflow.ondemand.entity.GoDriverApplication.Status;
import com.manzilflow.ondemand.entity.GoDriverDocument;
import com.manzilflow.ondemand.repository.GoDriverApplicationRepository;
import com.manzilflow.ondemand.repository.GoDriverDocumentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Independent Go drivers apply here; a super admin reviews, and approval creates the real driver account. */
@Service
public class GoDriverApplicationService {

    public static final Set<String> DOC_TYPES = Set.of("LICENSE", "RC", "ID_PROOF", "SELFIE", "VEHICLE");
    private static final Set<String> VEHICLES = Set.of("BIKE", "AUTO", "MINI_TRUCK");
    private static final String POOL_EMAIL = "go-drivers@manzilflow.internal";
    private static final long STORAGE_BUCKET = 0L;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GoDriverApplicationRepository applications;
    private final GoDriverDocumentRepository documents;
    private final CompanyRepository companies;
    private final DriverRepository drivers;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final DocumentStorage storage;
    private final DocumentFileValidator validator;
    private final ApplicationEventPublisher publisher;
    private final com.manzilflow.ondemand.repository.GoOrderRepository goOrders;
    private final com.manzilflow.customer.repository.CustomerRepository customerRepo;
    private final String adminEmail;
    private final String driverAppUrl;

    public GoDriverApplicationService(GoDriverApplicationRepository applications, GoDriverDocumentRepository documents,
                                      CompanyRepository companies, DriverRepository drivers, UserRepository users,
                                      PasswordEncoder passwordEncoder, DocumentStorage storage, DocumentFileValidator validator,
                                      ApplicationEventPublisher publisher,
                                      com.manzilflow.ondemand.repository.GoOrderRepository goOrders,
                                      com.manzilflow.customer.repository.CustomerRepository customerRepo,
                                      @Value("${app.platform.admin-email:}") String adminEmail,
                                      @Value("${app.go-frontend-url:}") String goUrl,
                                      @Value("${app.frontend-url:}") String frontendUrl) {
        this.applications = applications;
        this.documents = documents;
        this.companies = companies;
        this.drivers = drivers;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.storage = storage;
        this.validator = validator;
        this.publisher = publisher;
        this.goOrders = goOrders;
        this.customerRepo = customerRepo;
        this.adminEmail = adminEmail == null ? "" : adminEmail.trim();
        String base = goUrl == null || goUrl.isBlank() ? frontendUrl : goUrl;
        this.driverAppUrl = (base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + "/driver";
    }

    // ---------- applicant ----------

    @Transactional
    public Session register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        String phone = cleanPhone(request.phoneNumber());
        if (applications.existsByEmailIgnoreCase(email) || users.existsByEmailIgnoreCase(email))
            throw new DataConflictException("An account with this email already exists. Please sign in.");
        if (applications.existsByPhoneNumber(phone))
            throw new DataConflictException("An application with this phone number already exists. Please sign in.");
        GoDriverApplication app = new GoDriverApplication();
        app.setEmail(email);
        app.setPhoneNumber(phone);
        app.setFullName(request.fullName().trim());
        app.setPasswordHash(passwordEncoder.encode(request.password()));
        String token = newToken(app);
        applications.save(app);
        return new Session(token, detail(app));
    }

    @Transactional
    public Session login(LoginRequest request) {
        GoDriverApplication app = applications.findByEmailIgnoreCase(request.email().trim())
                .filter(a -> passwordEncoder.matches(request.password(), a.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        String token = newToken(app);
        return new Session(token, detail(app));
    }

    @Transactional(readOnly = true)
    public ApplicationDetail me(String token) {
        return detail(byToken(token));
    }

    @Transactional
    public ApplicationDetail update(String token, DetailsRequest r) {
        GoDriverApplication app = editable(token);
        if (r.fullName() != null && !r.fullName().isBlank()) app.setFullName(r.fullName().trim());
        if (r.vehicleType() != null && !r.vehicleType().isBlank()) {
            String type = r.vehicleType().trim().toUpperCase();
            if (!VEHICLES.contains(type)) throw new IllegalArgumentException("Choose Bike, Auto or Mini truck.");
            app.setVehicleType(type);
        }
        if (r.dateOfBirth() != null) {
            if (r.dateOfBirth().isAfter(LocalDate.now().minusYears(18))) throw new IllegalArgumentException("Drivers must be at least 18 years old.");
            app.setDateOfBirth(r.dateOfBirth());
        }
        if (r.licenseExpiry() != null) {
            if (!r.licenseExpiry().isAfter(LocalDate.now())) throw new IllegalArgumentException("Your driving licence has expired.");
            app.setLicenseExpiry(r.licenseExpiry());
        }
        if (r.city() != null) app.setCity(blank(r.city()));
        if (r.vehicleNumber() != null) app.setVehicleNumber(blank(r.vehicleNumber()) == null ? null : r.vehicleNumber().trim().toUpperCase());
        if (r.vehicleModel() != null) app.setVehicleModel(blank(r.vehicleModel()));
        if (r.licenseNumber() != null) app.setLicenseNumber(blank(r.licenseNumber()));
        if (r.idProofType() != null) app.setIdProofType(blank(r.idProofType()));
        if (r.idProofNumber() != null) app.setIdProofNumber(blank(r.idProofNumber()));
        if (r.payoutUpi() != null) app.setPayoutUpi(blank(r.payoutUpi()));
        if (r.payoutAccountName() != null) app.setPayoutAccountName(blank(r.payoutAccountName()));
        if (r.payoutAccountNumber() != null) app.setPayoutAccountNumber(blank(r.payoutAccountNumber()));
        if (r.payoutIfsc() != null) app.setPayoutIfsc(blank(r.payoutIfsc()));
        return detail(app);
    }

    @Transactional
    public ApplicationDetail upload(String token, String type, MultipartFile file) {
        GoDriverApplication app = editable(token);
        String docType = type.toUpperCase();
        if (!DOC_TYPES.contains(docType)) throw new IllegalArgumentException("Unknown document type.");
        var valid = validator.validate(file);
        String stored = storage.store(STORAGE_BUCKET, valid.extension(), valid.content());
        GoDriverDocument doc = documents.findByApplicationIdAndDocType(app.getId(), docType).orElseGet(GoDriverDocument::new);
        String old = doc.getStorageName();
        doc.setApplicationId(app.getId());
        doc.setDocType(docType);
        doc.setStorageName(stored);
        doc.setOriginalName(valid.originalFileName());
        doc.setContentType(valid.contentType());
        documents.save(doc);
        if (old != null) { try { storage.delete(STORAGE_BUCKET, old); } catch (RuntimeException ignored) { /* orphan file is harmless */ } }
        return detail(app);
    }

    @Transactional
    public ApplicationDetail submit(String token) {
        GoDriverApplication app = editable(token);
        List<String> missing = missing(app);
        if (!missing.isEmpty()) throw new IllegalArgumentException("Please complete: " + String.join(", ", missing));
        app.setStatus(Status.SUBMITTED);
        app.setSubmittedAt(Instant.now());
        app.setReviewNote(null);
        mail("go-driver-submitted", app.getEmail(), "We received your driver application", "Application received",
                "Thanks " + app.getFullName() + ". Our team will verify your documents and email you the result.", null, null);
        if (!adminEmail.isBlank()) {
            mail("go-driver-admin", adminEmail, "New driver application: " + app.getFullName(), "New driver application",
                    app.getFullName() + " (" + app.getPhoneNumber() + ") applied as a " + app.getVehicleType() + " driver in " + app.getCity() + ".",
                    "Open platform console", driverAppUrl.replace("/driver", "") + "/platform");
        }
        return detail(app);
    }

    // ---------- super admin ----------

    @Transactional(readOnly = true)
    public List<ApplicationSummary> list(String status) {
        List<GoDriverApplication> rows = status == null || status.isBlank()
                ? applications.findAllByOrderByIdDesc() : applications.findAllByStatusOrderByIdDesc(parse(status));
        return rows.stream().map(a -> new ApplicationSummary(a.getId(), a.getStatus().name(), a.getFullName(), a.getEmail(),
                a.getPhoneNumber(), a.getCity(), a.getVehicleType(), a.getVehicleNumber(), a.getCreatedAt(), a.getSubmittedAt())).toList();
    }

    @Transactional(readOnly = true)
    public ApplicationDetail get(Long id) { return detail(find(id)); }

    @Transactional(readOnly = true)
    public GoDriverDocument documentMeta(Long id, String type) {
        return documents.findByApplicationIdAndDocType(find(id).getId(), type.toUpperCase())
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
    }

    public Resource documentFile(GoDriverDocument doc) { return storage.load(STORAGE_BUCKET, doc.getStorageName()); }

    @Transactional
    public ApplicationDetail approve(Authentication admin, Long id) {
        GoDriverApplication app = find(id);
        if (app.getStatus() != Status.SUBMITTED) throw new DataConflictException("Only submitted applications can be approved.");
        if (users.existsByEmailIgnoreCase(app.getEmail())) throw new DataConflictException("A user with this email already exists.");
        // Driver phone numbers are globally unique: OTP sign-in resolves a
        // number across all companies and refuses ambiguous numbers.
        String digits = PhoneNumbers.digits(app.getPhoneNumber());
        boolean phoneTaken = digits.length() >= 4 && drivers
                .findAllByPhoneSuffix(digits.substring(digits.length() - 4)).stream()
                .anyMatch(other -> PhoneNumbers.digits(other.getPhoneNumber()).equals(digits));
        if (phoneTaken) throw new DataConflictException("Another driver already uses this phone number.");
        Company pool = companies.findByEmailIgnoreCase(POOL_EMAIL).orElseGet(() -> {
            Company c = new Company();
            c.setName("ManzilFlow Go (independent drivers)");
            c.setEmail(POOL_EMAIL);
            c.setPhone("0000000000");
            c.setAddress("ManzilFlow platform");
            c.setPlanName("INTERNAL");
            return companies.save(c);
        });
        String[] parts = app.getFullName().trim().split("\\s+", 2);
        Driver driver = new Driver();
        driver.setCompany(pool);
        driver.setDriverCode("GO-" + app.getId());
        driver.setFirstName(parts[0]);
        driver.setLastName(parts.length > 1 ? parts[1] : "-");
        driver.setPhoneNumber(app.getPhoneNumber());
        driver.setLicenseNumber(app.getLicenseNumber());
        driver.setLicenseExpiryDate(app.getLicenseExpiry());
        driver.setIndependent(true);
        driver.setGoVehicleType(app.getVehicleType());
        driver.setVehicleNumber(app.getVehicleNumber());
        driver = drivers.save(driver);
        User user = new User();
        user.setFirstName(driver.getFirstName());
        user.setLastName(driver.getLastName());
        user.setEmail(app.getEmail());
        user.setPassword(app.getPasswordHash());
        user.setRole(Role.DRIVER);
        user.setCompany(pool);
        user.setDriver(driver);
        users.save(user);
        app.setDriverId(driver.getId());
        review(app, admin, Status.APPROVED, null);
        mail("go-driver-approved", app.getEmail(), "You are approved to drive with ManzilFlow Go", "You're approved",
                "Welcome aboard, " + app.getFullName() + ". Sign in with your email and password to start receiving jobs.",
                "Open driver app", driverAppUrl);
        return detail(app);
    }

    @Transactional
    public ApplicationDetail reject(Authentication admin, Long id, String note) {
        GoDriverApplication app = reviewable(id);
        review(app, admin, Status.REJECTED, note);
        mail("go-driver-rejected", app.getEmail(), "Update on your driver application", "Application not approved",
                "We could not approve your application. Reason: " + note, null, null);
        return detail(app);
    }

    @Transactional
    public ApplicationDetail requestChanges(Authentication admin, Long id, String note) {
        GoDriverApplication app = reviewable(id);
        review(app, admin, Status.NEEDS_CHANGES, note);
        mail("go-driver-changes", app.getEmail(), "Please update your driver application", "Changes needed",
                "Please fix the following and submit again: " + note, "Open driver app", driverAppUrl);
        return detail(app);
    }

    @Transactional
    public ApplicationDetail setSuspended(Authentication admin, Long id, boolean suspended) {
        GoDriverApplication app = find(id);
        if (suspended ? app.getStatus() != Status.APPROVED : app.getStatus() != Status.SUSPENDED)
            throw new DataConflictException(suspended ? "Only approved drivers can be suspended." : "This driver is not suspended.");
        Driver driver = drivers.findById(app.getDriverId()).orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        driver.setActive(!suspended);
        users.findByDriver(driver).ifPresent(u -> u.setEnabled(!suspended));
        app.setStatus(suspended ? Status.SUSPENDED : Status.APPROVED);
        app.setReviewedBy(admin.getName());
        app.setReviewedAt(Instant.now());
        return detail(app);
    }

    /** The driver's selfie, visible only to the customer who owns an order that has this driver. */
    @Transactional(readOnly = true)
    public GoDriverDocument driverPhoto(Authentication customer, Long orderId) {
        var owner = customerRepo.findByPhoneNumber(customer.getName()).orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
        var order = goOrders.findById(orderId).filter(o -> o.getCustomer().getId().equals(owner.getId()) && o.getDriver() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
        return applications.findAll().stream().filter(a -> order.getDriver().getId().equals(a.getDriverId())).findFirst()
                .flatMap(a -> documents.findByApplicationIdAndDocType(a.getId(), "SELFIE"))
                .filter(d -> d.getContentType() != null && d.getContentType().startsWith("image/"))
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
    }

    // ---------- helpers ----------

    private GoDriverApplication reviewable(Long id) {
        GoDriverApplication app = find(id);
        if (app.getStatus() != Status.SUBMITTED) throw new DataConflictException("Only submitted applications can be reviewed.");
        return app;
    }

    private void review(GoDriverApplication app, Authentication admin, Status status, String note) {
        app.setStatus(status);
        app.setReviewNote(note);
        app.setReviewedBy(admin.getName());
        app.setReviewedAt(Instant.now());
    }

    private GoDriverApplication find(Long id) {
        return applications.findById(id).orElseThrow(() -> new ResourceNotFoundException("Application not found"));
    }

    private GoDriverApplication byToken(String token) {
        if (token == null || token.isBlank()) throw new BadCredentialsException("Invalid credentials");
        return applications.findByTokenHash(hash(token)).orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
    }

    private GoDriverApplication editable(String token) {
        GoDriverApplication app = byToken(token);
        if (app.getStatus() != Status.DRAFT && app.getStatus() != Status.NEEDS_CHANGES)
            throw new DataConflictException("This application can no longer be edited.");
        return app;
    }

    private String newToken(GoDriverApplication app) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        app.setTokenHash(hash(token));
        return token;
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private List<String> missing(GoDriverApplication a) {
        List<String> m = new ArrayList<>();
        if (a.getCity() == null) m.add("city");
        if (a.getDateOfBirth() == null) m.add("date of birth");
        if (a.getVehicleType() == null) m.add("vehicle type");
        if (a.getVehicleNumber() == null) m.add("vehicle number");
        if (a.getLicenseNumber() == null) m.add("licence number");
        if (a.getLicenseExpiry() == null) m.add("licence expiry");
        if (a.getIdProofType() == null || a.getIdProofNumber() == null) m.add("ID proof");
        if (a.getPayoutUpi() == null && (a.getPayoutAccountNumber() == null || a.getPayoutIfsc() == null)) m.add("payout details (UPI or bank account)");
        if (a.getId() != null) {
            Set<String> have = new java.util.HashSet<>();
            documents.findByApplicationId(a.getId()).forEach(d -> have.add(d.getDocType()));
            for (String type : DOC_TYPES.stream().sorted().toList()) if (!have.contains(type)) m.add("document " + type.toLowerCase().replace('_', ' '));
        }
        return m;
    }

    private ApplicationDetail detail(GoDriverApplication a) {
        List<DocumentInfo> docs = documents.findByApplicationId(a.getId()).stream()
                .map(d -> new DocumentInfo(d.getDocType(), d.getOriginalName(), d.getContentType(), d.getUpdatedAt())).toList();
        boolean open = a.getStatus() == Status.DRAFT || a.getStatus() == Status.NEEDS_CHANGES;
        return new ApplicationDetail(a.getId(), a.getStatus().name(), a.getReviewNote(), a.getEmail(), a.getPhoneNumber(), a.getFullName(), a.getCity(),
                a.getDateOfBirth(), a.getVehicleType(), a.getVehicleNumber(), a.getVehicleModel(), a.getLicenseNumber(), a.getLicenseExpiry(),
                a.getIdProofType(), a.getIdProofNumber(), a.getPayoutUpi(), a.getPayoutAccountName(), a.getPayoutAccountNumber(), a.getPayoutIfsc(),
                a.getSubmittedAt(), a.getReviewedAt(), a.getReviewedBy(), a.getDriverId(), open ? missing(a) : List.of(), docs);
    }

    private Status parse(String status) {
        try { return Status.valueOf(status.toUpperCase()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Unknown status"); }
    }

    private void mail(String type, String to, String subject, String heading, String message, String button, String url) {
        var mail = EmailTemplates.notice(subject, heading, message, button, url);
        publisher.publishEvent(new HtmlEmailRequestedEvent(type, to, mail.subject(), mail.html(), mail.text()));
    }

    private static String blank(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    private static String cleanPhone(String value) { return value.replaceAll("[\\s-]", ""); }
}
