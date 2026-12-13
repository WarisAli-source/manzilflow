package com.manzilflow.document.service;

import java.time.Instant;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.document.dto.request.ProofOfDeliveryRequest;
import com.manzilflow.document.dto.response.ProofOfDeliveryResponse;
import com.manzilflow.document.entity.Document;
import com.manzilflow.document.entity.DocumentType;
import com.manzilflow.document.entity.ProofOfDelivery;
import com.manzilflow.document.repository.DocumentRepository;
import com.manzilflow.document.repository.ProofOfDeliveryRepository;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.Role;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProofOfDeliveryService {

    private final ProofOfDeliveryRepository proofRepository;
    private final DocumentRepository documentRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;

    public ProofOfDeliveryService(ProofOfDeliveryRepository proofRepository,
                                 DocumentRepository documentRepository,
                                 ShipmentRepository shipmentRepository,
                                 UserRepository userRepository) {
        this.proofRepository = proofRepository;
        this.documentRepository = documentRepository;
        this.shipmentRepository = shipmentRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public ProofOfDeliveryResponse create(Authentication authentication, Long shipmentId,
                                          ProofOfDeliveryRequest request) {
        User user = currentUser(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCompany(shipmentId, user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (user.getRole() == Role.DRIVER
                && (user.getDriver() == null || !user.getDriver().isActive()
                || shipment.getAssignedDriver() == null
                || !user.getDriver().getId().equals(shipment.getAssignedDriver().getId()))) {
            throw new AccessDeniedException("Shipment is not assigned to this driver");
        }
        if (shipment.getStatus() != ShipmentStatus.DELIVERED) {
            throw new IllegalArgumentException(
                    "Proof of delivery can only be recorded for delivered shipments");
        }
        if (proofRepository.existsByShipment(shipment)) {
            throw new DataConflictException("Proof of delivery already exists");
        }

        Document deliveryDocument = documentRepository
                .findByIdAndShipmentAndCompanyAndDocumentType(
                        request.deliveryDocumentId(), shipment, user.getCompany(),
                        DocumentType.DELIVERY_PROOF)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Delivery proof document not found for this shipment"));
        Document signatureDocument = request.signatureDocumentId() == null ? null
                : documentRepository.findByIdAndShipmentAndCompanyAndDocumentType(
                        request.signatureDocumentId(), shipment, user.getCompany(),
                        DocumentType.SIGNATURE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Signature document not found for this shipment"));

        if ((request.latitude() == null) != (request.longitude() == null)) {
            throw new IllegalArgumentException(
                    "Latitude and longitude must be provided together");
        }
        ProofOfDelivery proof = new ProofOfDelivery();
        proof.setShipment(shipment);
        proof.setDeliveryDocument(deliveryDocument);
        proof.setSignatureDocument(signatureDocument);
        proof.setRecipientName(request.recipientName().trim());
        proof.setDeliveredAt(request.deliveredAt() == null ? Instant.now() : request.deliveredAt());
        proof.setLatitude(request.latitude());
        proof.setLongitude(request.longitude());
        proof.setCapturedBy(user);
        return ProofOfDeliveryResponse.from(proofRepository.save(proof));
    }

    @Transactional(readOnly = true)
    public ProofOfDeliveryResponse get(Authentication authentication, Long shipmentId) {
        User user = currentUser(authentication);
        Shipment shipment = shipmentRepository.findByIdAndCompany(shipmentId, user.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        if (user.getRole() == Role.DRIVER
                && (user.getDriver() == null || !user.getDriver().isActive()
                || shipment.getAssignedDriver() == null
                || !user.getDriver().getId().equals(shipment.getAssignedDriver().getId()))) {
            throw new AccessDeniedException("Shipment is not assigned to this driver");
        }
        return proofRepository.findByShipment(shipment).map(ProofOfDeliveryResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Proof of delivery not found"));
    }

    private User currentUser(Authentication authentication) {
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
