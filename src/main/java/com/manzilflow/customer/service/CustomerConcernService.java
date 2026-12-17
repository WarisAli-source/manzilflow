package com.manzilflow.customer.service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.dto.request.CreateConcernRequest;
import com.manzilflow.customer.dto.request.UpdateConcernRequest;
import com.manzilflow.customer.dto.response.ConcernAttachmentResponse;
import com.manzilflow.customer.entity.CustomerConcernAttachment;
import com.manzilflow.customer.repository.CustomerConcernAttachmentRepository;
import com.manzilflow.document.service.DocumentFileValidator;
import com.manzilflow.document.service.DocumentStorage;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;
import com.manzilflow.customer.dto.response.ConcernResponse;
import com.manzilflow.customer.dto.response.ConcernTimelineEntry;
import com.manzilflow.customer.entity.ConcernHistoryActorType;
import com.manzilflow.customer.entity.ConcernHistoryEventType;
import com.manzilflow.customer.entity.ConcernStatus;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerConcern;
import com.manzilflow.customer.entity.CustomerConcernHistory;
import com.manzilflow.customer.repository.CustomerConcernHistoryRepository;
import com.manzilflow.customer.repository.CustomerConcernRepository;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.notification.service.InAppNotificationService;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerConcernService {
    private static final int MAX_ATTACHMENTS_PER_SIDE = 5;
    // Forward-only lifecycle; CLOSED is terminal (attachments are already
    // rejected once closed). Same-status updates stay idempotent no-ops.
    private static final Map<ConcernStatus, Set<ConcernStatus>> ALLOWED_TRANSITIONS = Map.of(
            ConcernStatus.OPEN,
            Set.of(ConcernStatus.IN_PROGRESS, ConcernStatus.RESOLVED, ConcernStatus.CLOSED),
            ConcernStatus.IN_PROGRESS, Set.of(ConcernStatus.RESOLVED, ConcernStatus.CLOSED),
            ConcernStatus.RESOLVED, Set.of(ConcernStatus.CLOSED),
            ConcernStatus.CLOSED, Set.of());
    private final CustomerConcernRepository concernRepository;
    private final CustomerConcernHistoryRepository historyRepository;
    private final CustomerRepository customerRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final CustomerAccountService customerAccountService;
    private final ApplicationEventPublisher eventPublisher;
    private final InAppNotificationService inAppNotificationService;
    private final CustomerConcernAttachmentRepository attachmentRepository;
    private final DocumentFileValidator fileValidator;
    private final DocumentStorage storage;

    public CustomerConcernService(CustomerConcernRepository concernRepository,
                                  CustomerConcernHistoryRepository historyRepository,
                                  CustomerRepository customerRepository,
                                  ShipmentRepository shipmentRepository,
                                  UserRepository userRepository,
                                  CustomerAccountService customerAccountService,
                                  ApplicationEventPublisher eventPublisher,
                                  InAppNotificationService inAppNotificationService,
                                  CustomerConcernAttachmentRepository attachmentRepository,
                                  DocumentFileValidator fileValidator,
                                  DocumentStorage storage) {
        this.concernRepository = concernRepository;
        this.historyRepository = historyRepository;
        this.customerRepository = customerRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
        this.customerAccountService = customerAccountService;
        this.eventPublisher = eventPublisher;
        this.inAppNotificationService = inAppNotificationService;
        this.attachmentRepository = attachmentRepository;
        this.fileValidator = fileValidator;
        this.storage = storage;
    }

    @Transactional
    public ConcernResponse create(Authentication authentication, Long shipmentId,
                                  CreateConcernRequest request) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCustomer_Id(
                        shipmentId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        CustomerConcern concern = new CustomerConcern();
        concern.setCustomer(customer);
        concern.setShipment(shipment);
        concern.setCategory(request.category());
        concern.setDescription(request.description().trim());
        concern.setStatus(ConcernStatus.OPEN);
        Instant now = Instant.now();
        concern.setCreatedAt(now);
        concern.setUpdatedAt(now);
        concern = concernRepository.save(concern);
        record(concern, ConcernHistoryEventType.CREATED, ConcernHistoryActorType.CUSTOMER,
                null, customer, null, ConcernStatus.OPEN, null, null, now);
        inAppNotificationService.notifyCompanyStaff(shipment.getCompany(),
                "New shipment concern",
                "A customer reported a concern for shipment " + shipment.getShipmentNumber() + ".",
                "CONCERN", concern.getId());
        return response(concern);
    }

    @Transactional(readOnly = true)
    public List<ConcernResponse> customerConcerns(Authentication authentication) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        return responses(concernRepository.findAllByCustomerOrderByCreatedAtDesc(customer));
    }

    @Transactional(readOnly = true)
    public ConcernResponse customerConcern(Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        return concernRepository.findByIdAndCustomer(id, customer)
                .map(this::response)
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
    }

    @Transactional(readOnly = true)
    public List<ConcernResponse> companyQueue(Authentication authentication, ConcernStatus status) {
        User actor = companyUser(authentication);
        List<CustomerConcern> concerns = status == null
                ? concernRepository.findAllByShipment_CompanyOrderByCreatedAtAsc(actor.getCompany())
                : concernRepository.findAllByShipment_CompanyAndStatusOrderByCreatedAtAsc(
                        actor.getCompany(), status);
        return responses(concerns);
    }

    @Transactional
    public ConcernResponse update(Authentication authentication, Long id,
                                  UpdateConcernRequest request) {
        User actor = companyUser(authentication);
        CustomerConcern concern = concernRepository
                .findByIdAndShipment_Company(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
        if (request.status() == null && request.companyResponse() == null
                && request.assignedUserId() == null) {
            throw new IllegalArgumentException("At least one concern update is required");
        }
        if (request.companyResponse() != null && request.companyResponse().isBlank()) {
            throw new IllegalArgumentException("Company response must not be blank");
        }
        if (request.status() != null && request.status() != concern.getStatus()
                && !ALLOWED_TRANSITIONS.get(concern.getStatus()).contains(request.status())) {
            throw new DataConflictException(
                    "Invalid concern status transition from " + concern.getStatus()
                            + " to " + request.status());
        }
        Instant now = Instant.now();
        boolean statusChanged = false;
        boolean responseChanged = false;
        boolean assigneeChanged = false;
        if (request.status() != null) {
            ConcernStatus previousStatus = concern.getStatus();
            if (previousStatus != request.status()) {
                concern.setStatus(request.status());
                statusChanged = true;
                record(concern, ConcernHistoryEventType.STATUS_CHANGED,
                        ConcernHistoryActorType.COMPANY, actor, null, previousStatus,
                        request.status(), null, null, now);
            }
        }
        if (request.companyResponse() != null) {
            String nextResponse = request.companyResponse().trim();
            if (!Objects.equals(concern.getCompanyResponse(), nextResponse)) {
                ConcernHistoryEventType eventType = concern.getCompanyResponse() == null
                        || concern.getCompanyResponse().isBlank()
                        ? ConcernHistoryEventType.RESPONSE_ADDED
                        : ConcernHistoryEventType.RESPONSE_UPDATED;
                concern.setCompanyResponse(nextResponse);
                concern.setRespondedAt(now);
                responseChanged = true;
                record(concern, eventType, ConcernHistoryActorType.COMPANY, actor, null,
                        null, null, nextResponse, null, now);
            }
        }
        if (request.assignedUserId() != null) {
            User assignee = userRepository.findByIdAndCompany(
                            request.assignedUserId(), actor.getCompany())
                    .orElseThrow(() -> new ResourceNotFoundException("Assignee not found"));
            if (assignee.getRole() != Role.COMPANY_ADMIN && assignee.getRole() != Role.DISPATCHER) {
                throw new IllegalArgumentException(
                        "Concerns can only be assigned to an administrator or dispatcher");
            }
            if (concern.getAssignedTo() == null
                    || !concern.getAssignedTo().getId().equals(assignee.getId())) {
                concern.setAssignedTo(assignee);
                assigneeChanged = true;
                record(concern, ConcernHistoryEventType.ASSIGNED,
                        ConcernHistoryActorType.COMPANY, actor, null, null, null,
                        null, assignee, now);
            }
        }
        if (!statusChanged && !responseChanged && !assigneeChanged) {
            return response(concern);
        }
        concern.setUpdatedByUser(actor);
        concern.setUpdatedAt(now);
        concern = concernRepository.save(concern);
        String message = responseChanged
                ? "Company response to your shipment concern: " + concern.getCompanyResponse()
                : statusChanged
                ? "Your shipment concern status is now " + concern.getStatus() + "."
                : "Your shipment concern has been assigned to the delivery team.";
        eventPublisher.publishEvent(new NotificationRequestedEvent(
                "customer-concern-" + concern.getId() + "-" + UUID.randomUUID(),
                concern.getCustomer().getEmail(), concern.getCustomer().getPhoneNumber(),
                "Shipment concern updated", message, "CONCERN", concern.getId()));
        return response(concern);
    }

    @Transactional
    public ConcernAttachmentResponse addCustomerAttachment(Authentication authentication,
                                                           Long concernId, MultipartFile file) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        CustomerConcern concern = concernRepository.findByIdAndCustomer(concernId, customer)
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
        ConcernAttachmentResponse saved =
                addAttachment(concern, ConcernHistoryActorType.CUSTOMER, file);
        inAppNotificationService.notifyCompanyStaff(concern.getShipment().getCompany(),
                "New concern attachment",
                "A customer attached a file to a concern for shipment "
                        + concern.getShipment().getShipmentNumber() + ".",
                "CONCERN", concern.getId());
        return saved;
    }

    @Transactional
    public ConcernAttachmentResponse addCompanyAttachment(Authentication authentication,
                                                          Long concernId, MultipartFile file) {
        User actor = companyUser(authentication);
        CustomerConcern concern = concernRepository
                .findByIdAndShipment_Company(concernId, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
        ConcernAttachmentResponse saved =
                addAttachment(concern, ConcernHistoryActorType.COMPANY, file);
        eventPublisher.publishEvent(new NotificationRequestedEvent(
                "customer-concern-" + concern.getId() + "-" + UUID.randomUUID(),
                concern.getCustomer().getEmail(), concern.getCustomer().getPhoneNumber(),
                "Shipment concern updated", "A file was added to your shipment concern.",
                "CONCERN", concern.getId()));
        return saved;
    }

    @Transactional(readOnly = true)
    public AttachmentDownload customerAttachment(Authentication authentication,
                                                 Long concernId, Long attachmentId) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        CustomerConcern concern = concernRepository.findByIdAndCustomer(concernId, customer)
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
        return download(concern, attachmentId);
    }

    @Transactional(readOnly = true)
    public AttachmentDownload companyAttachment(Authentication authentication,
                                                Long concernId, Long attachmentId) {
        User actor = companyUser(authentication);
        CustomerConcern concern = concernRepository
                .findByIdAndShipment_Company(concernId, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Concern not found"));
        return download(concern, attachmentId);
    }

    private ConcernAttachmentResponse addAttachment(CustomerConcern concern,
                                                    ConcernHistoryActorType uploader,
                                                    MultipartFile file) {
        if (concern.getStatus() == ConcernStatus.CLOSED) {
            throw new IllegalArgumentException("Files cannot be added to a closed concern");
        }
        if (attachmentRepository.countByConcernAndUploadedByType(concern, uploader)
                >= MAX_ATTACHMENTS_PER_SIDE) {
            throw new IllegalArgumentException(
                    "A concern can hold at most " + MAX_ATTACHMENTS_PER_SIDE + " files per side");
        }
        var validated = fileValidator.validate(file);
        CustomerConcernAttachment attachment = new CustomerConcernAttachment();
        attachment.setConcern(concern);
        attachment.setUploadedByType(uploader);
        attachment.setOriginalFileName(validated.originalFileName());
        attachment.setContentType(validated.contentType());
        attachment.setFileSize(validated.content().length);
        attachment.setStorageFileName(storage.store(concern.getShipment().getCompany().getId(),
                validated.extension(), validated.content()));
        return ConcernAttachmentResponse.from(attachmentRepository.save(attachment));
    }

    private AttachmentDownload download(CustomerConcern concern, Long attachmentId) {
        CustomerConcernAttachment attachment = attachmentRepository
                .findByIdAndConcern(attachmentId, concern)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));
        return new AttachmentDownload(
                storage.load(concern.getShipment().getCompany().getId(),
                        attachment.getStorageFileName()),
                attachment.getOriginalFileName(), attachment.getContentType(),
                attachment.getFileSize());
    }

    public record AttachmentDownload(Resource resource, String fileName,
                                     String contentType, long size) {}

    private ConcernResponse response(CustomerConcern concern) {
        List<ConcernTimelineEntry> timeline = historyRepository
                .findAllByConcern_IdInOrderByOccurredAtAscIdAsc(List.of(concern.getId()))
                .stream().map(ConcernTimelineEntry::from).toList();
        List<ConcernAttachmentResponse> attachments = attachmentRepository
                .findAllByConcern_IdInOrderByCreatedAtAscIdAsc(List.of(concern.getId()))
                .stream().map(ConcernAttachmentResponse::from).toList();
        return ConcernResponse.from(concern, timeline, attachments);
    }

    private List<ConcernResponse> responses(List<CustomerConcern> concerns) {
        if (concerns.isEmpty()) {
            return List.of();
        }
        Collection<Long> concernIds = concerns.stream().map(CustomerConcern::getId).toList();
        Map<Long, List<ConcernTimelineEntry>> timelineByConcern = historyRepository
                .findAllByConcern_IdInOrderByOccurredAtAscIdAsc(concernIds)
                .stream()
                .collect(Collectors.groupingBy(
                        event -> event.getConcern().getId(),
                        Collectors.mapping(ConcernTimelineEntry::from, Collectors.toList())));
        Map<Long, List<ConcernAttachmentResponse>> attachmentsByConcern = attachmentRepository
                .findAllByConcern_IdInOrderByCreatedAtAscIdAsc(concernIds)
                .stream()
                .collect(Collectors.groupingBy(
                        attachment -> attachment.getConcern().getId(),
                        Collectors.mapping(ConcernAttachmentResponse::from, Collectors.toList())));
        return concerns.stream()
                .map(concern -> ConcernResponse.from(concern,
                        timelineByConcern.getOrDefault(concern.getId(), List.of()),
                        attachmentsByConcern.getOrDefault(concern.getId(), List.of())))
                .toList();
    }

    private void record(CustomerConcern concern, ConcernHistoryEventType eventType,
                        ConcernHistoryActorType actorType, User actorUser, Customer actorCustomer,
                        ConcernStatus oldStatus, ConcernStatus newStatus, String message,
                        User assignedTo, Instant occurredAt) {
        CustomerConcernHistory event = new CustomerConcernHistory();
        event.setConcern(concern);
        event.setEventType(eventType);
        event.setActorType(actorType);
        event.setActorUser(actorUser);
        event.setActorCustomer(actorCustomer);
        event.setOldStatus(oldStatus);
        event.setNewStatus(newStatus);
        event.setMessage(message);
        event.setAssignedTo(assignedTo);
        event.setOccurredAt(occurredAt);
        historyRepository.save(event);
    }

    private User companyUser(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() != Role.COMPANY_ADMIN && user.getRole() != Role.DISPATCHER) {
            throw new AccessDeniedException("Only administrators and dispatchers can manage concerns");
        }
        return user;
    }
}
