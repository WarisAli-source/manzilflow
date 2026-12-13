package com.manzilflow.document.service;


import com.manzilflow.document.dto.response.DocumentResponse;
import com.manzilflow.document.entity.Document;
import com.manzilflow.document.entity.DocumentType;
import com.manzilflow.document.exception.DocumentStorageException;
import com.manzilflow.document.repository.DocumentRepository;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.manzilflow.company.entity.Company;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentService {

    private static final Map<String, String> SUPPORTED_TYPES = Map.of(
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".png", "image/png",
            ".pdf", "application/pdf"
    );

    private final DocumentRepository documentRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final LocalDocumentStorage storage;
    private final long maxFileSize;

    public DocumentService(DocumentRepository documentRepository,
                           ShipmentRepository shipmentRepository,
                           UserRepository userRepository,
                           LocalDocumentStorage storage,
                           @Value("${app.documents.max-size-bytes:10485760}") long maxFileSize) {
        this.documentRepository = documentRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.maxFileSize = maxFileSize;
    }

    @Transactional
    public DocumentResponse upload(Authentication authentication, Long shipmentId,
                                   DocumentType documentType, MultipartFile file) {
        User user = currentUser(authentication);
        Shipment shipment = findShipment(shipmentId, user.getCompany());
        authorizeShipmentDocument(user, shipment, documentType);

        ValidatedFile validatedFile = validateFile(file);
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
        storage.delete(user.getCompany().getId(), document.getStorageFileName());
        documentRepository.delete(document);
    }

    private ValidatedFile validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A non-empty file is required");
        }
        if (file.getSize() > maxFileSize) {
            throw new IllegalArgumentException("File exceeds the 10 MB size limit");
        }

        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            throw new IllegalArgumentException("File name is required");
        }
        String fileName = original.replace('\\', '/');
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1).trim();
        if (fileName.isBlank() || fileName.length() > 255) {
            throw new IllegalArgumentException("Invalid file name");
        }

        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "" : fileName.substring(dot).toLowerCase(Locale.ROOT);
        String expectedContentType = SUPPORTED_TYPES.get(extension);
        if (expectedContentType == null) {
            throw new IllegalArgumentException("Only JPG, JPEG, PNG, and PDF files are supported");
        }
        if (!expectedContentType.equalsIgnoreCase(file.getContentType())) {
            throw new IllegalArgumentException("File content type does not match its extension");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new DocumentStorageException("Could not read uploaded document", exception);
        }
        if (!hasExpectedSignature(extension, content)) {
            throw new IllegalArgumentException("File content does not match its extension");
        }
        return new ValidatedFile(fileName, extension, expectedContentType, content);
    }

    private boolean hasExpectedSignature(String extension, byte[] content) {
        return switch (extension) {
            case ".jpg", ".jpeg" -> content.length >= 3
                    && (content[0] & 0xFF) == 0xFF
                    && (content[1] & 0xFF) == 0xD8
                    && (content[2] & 0xFF) == 0xFF;
            case ".png" -> content.length >= 8
                    && (content[0] & 0xFF) == 0x89
                    && content[1] == 0x50
                    && content[2] == 0x4E
                    && content[3] == 0x47
                    && content[4] == 0x0D
                    && content[5] == 0x0A
                    && content[6] == 0x1A
                    && content[7] == 0x0A;
            case ".pdf" -> content.length >= 5
                    && content[0] == 0x25
                    && content[1] == 0x50
                    && content[2] == 0x44
                    && content[3] == 0x46
                    && content[4] == 0x2D;
            default -> false;
        };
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

    private record ValidatedFile(String originalFileName, String extension,
                                 String contentType, byte[] content) {}
}
