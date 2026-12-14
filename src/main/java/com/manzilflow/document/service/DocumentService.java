package com.manzilflow.document.service;


import com.manzilflow.document.dto.response.DocumentResponse;
import com.manzilflow.document.entity.Document;
import com.manzilflow.document.entity.DocumentType;
import com.manzilflow.document.repository.DocumentRepository;
import com.manzilflow.document.service.DocumentFileValidator.ValidatedFile;
import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final DocumentStorage storage;
    private final DocumentFileValidator fileValidator;

    public DocumentService(DocumentRepository documentRepository,
                           ShipmentRepository shipmentRepository,
                           UserRepository userRepository,
                           DocumentStorage storage,
                           DocumentFileValidator fileValidator) {
        this.documentRepository = documentRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.fileValidator = fileValidator;
    }

    @Transactional
    public DocumentResponse upload(Authentication authentication, Long shipmentId,
                                   DocumentType documentType, MultipartFile file) {
        User user = currentUser(authentication);
        Shipment shipment = findShipment(shipmentId, user.getCompany());
        authorizeShipmentDocument(user, shipment, documentType);

        ValidatedFile validatedFile = fileValidator.validate(file);
        String storageFileName = storage.store(
                user.getCompany().getId(), validatedFile.extension(), validatedFile.content());

        Document document = new Document();
        document.setCompany(user.getCompany());
        document.setShipment(shipment);
        document.setDocumentType(documentType);
        document.setOriginalFileName(validatedFile.originalFileName());
        document.setStorageFileName(storageFileName);
        document.setContentType(validatedFile.contentType());
        document.setFileSize(validatedFile.content().length);
        return DocumentResponse.from(documentRepository.save(document));
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> list(Authentication authentication, Long shipmentId) {
        User user = currentUser(authentication);
        Shipment shipment = findShipment(shipmentId, user.getCompany());
        authorizeShipmentAccess(user, shipment);
        return documentRepository.findAllByShipmentOrderByCreatedAtDesc(shipment).stream()
                .map(DocumentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DownloadDocument download(Authentication authentication, Long documentId) {
        User user = currentUser(authentication);
        Document document = findDocument(documentId, user.getCompany());
        authorizeShipmentAccess(user, document.getShipment());
        return new DownloadDocument(
                storage.load(user.getCompany().getId(), document.getStorageFileName()),
                document.getOriginalFileName(),
                document.getContentType(),
                document.getFileSize()
        );
    }

    @Transactional
    public void delete(Authentication authentication, Long documentId) {
        User user = currentUser(authentication);
        Document document = findDocument(documentId, user.getCompany());
        if (document.getShipment().getStatus() == ShipmentStatus.DELIVERED
                && (document.getDocumentType() == DocumentType.PICKUP_PROOF
                || document.getDocumentType() == DocumentType.DELIVERY_PROOF
                || document.getDocumentType() == DocumentType.SIGNATURE)) {
            throw new IllegalArgumentException(
                    "Delivery evidence cannot be deleted after delivery");
        }
        storage.delete(user.getCompany().getId(), document.getStorageFileName());
        documentRepository.delete(document);
    }

    private void authorizeShipmentDocument(User user, Shipment shipment,
                                           DocumentType documentType) {
        authorizeShipmentAccess(user, shipment);
        if (user.getRole() == Role.DRIVER
                && documentType != DocumentType.PICKUP_PROOF
                && documentType != DocumentType.DELIVERY_PROOF
                && documentType != DocumentType.SIGNATURE) {
            throw new AccessDeniedException("Drivers can upload pickup or delivery proof only");
        }
    }

    private void authorizeShipmentAccess(User user, Shipment shipment) {
        if (user.getRole() == Role.DRIVER
                && (user.getDriver() == null || !user.getDriver().isActive()
                || shipment.getAssignedDriver() == null
                || !user.getDriver().getId().equals(shipment.getAssignedDriver().getId()))) {
            throw new AccessDeniedException("Shipment is not assigned to this driver");
        }
    }

    private Shipment findShipment(Long shipmentId, Company company) {
        return shipmentRepository.findByIdAndCompany(shipmentId, company)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
    }

    private Document findDocument(Long documentId, Company company) {
        return documentRepository.findByIdAndCompany(documentId, company)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    public record DownloadDocument(Resource resource, String fileName,
                                   String contentType, long size) {}
}
