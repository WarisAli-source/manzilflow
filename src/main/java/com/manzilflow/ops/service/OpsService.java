package com.manzilflow.ops.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import com.manzilflow.notification.template.EmailTemplates;
import com.manzilflow.ops.dto.OpsDtos.*;
import com.manzilflow.ops.entity.CodEntry;
import com.manzilflow.ops.entity.DeliveryAttempt;
import com.manzilflow.ops.entity.RateCard;
import com.manzilflow.ops.repository.CodEntryRepository;
import com.manzilflow.ops.repository.DeliveryAttemptRepository;
import com.manzilflow.ops.repository.RateCardRepository;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Failed-delivery handling (NDR), cash on delivery ledger and rate cards. All data is per company. */
@Service
public class OpsService {

    private final UserRepository users;
    private final ShipmentRepository shipments;
    private final DeliveryAttemptRepository attempts;
    private final CodEntryRepository cod;
    private final RateCardRepository rateCards;
    private final ApplicationEventPublisher publisher;

    public OpsService(UserRepository users, ShipmentRepository shipments,
                      DeliveryAttemptRepository attempts, CodEntryRepository cod,
                      RateCardRepository rateCards, ApplicationEventPublisher publisher) {
        this.users = users;
        this.shipments = shipments;
        this.attempts = attempts;
        this.cod = cod;
        this.rateCards = rateCards;
        this.publisher = publisher;
    }

    // ---- NDR ----

    @Transactional
    public AttemptResponse reportFailedAttempt(Authentication auth, Long shipmentId,
                                               FailedAttemptRequest request) {
        User actor = actor(auth);
        Driver driver = driverOf(actor);
        Shipment shipment = ownShipment(actor, shipmentId);
        requireAssignedTo(shipment, driver);
        if (shipment.getStatus() != ShipmentStatus.OUT_FOR_DELIVERY
                && shipment.getStatus() != ShipmentStatus.IN_TRANSIT) {
            throw new IllegalArgumentException("A failed attempt can only be reported while the shipment is out for delivery");
        }
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setShipment(shipment);
        attempt.setDriver(driver);
        attempt.setReason(request.reason());
        attempt.setNote(request.note());
        attempt.setReattemptOn(request.reattemptOn());
        attempt.setAttemptedAt(Instant.now());
        attempts.save(attempt);
        notifyCustomer(shipment, request);
        return AttemptResponse.from(attempt, attempts.countByShipment(shipment));
    }

    @Transactional(readOnly = true)
    public List<AttemptResponse> openAttempts(Authentication auth) {
        Company company = actor(auth).getCompany();
        return attempts.findOpen(company, ShipmentStatus.ACTIVE).stream()
                .map(a -> AttemptResponse.from(a, attempts.countByShipment(a.getShipment())))
                .toList();
    }

    @Transactional
    public AttemptResponse resolve(Authentication auth, Long attemptId, ResolveRequest request) {
        Company company = actor(auth).getCompany();
        // Row lock: concurrent resolves serialise, so exactly one wins and
        // the other sees resolved=true and conflicts.
        DeliveryAttempt attempt = attempts.findByIdForUpdate(attemptId)
                .filter(a -> a.getShipment().getCompany().getId().equals(company.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (attempt.isResolved()) {
            throw new DataConflictException("This attempt is already resolved");
        }
        attempt.setResolved(true);
        attempt.setResolutionNote(request.note());
        if (request.reattemptOn() != null) {
            attempt.setReattemptOn(request.reattemptOn());
        }
        return AttemptResponse.from(attempt, attempts.countByShipment(attempt.getShipment()));
    }

    private void notifyCustomer(Shipment shipment, FailedAttemptRequest request) {
        String to = shipment.getCustomerEmail();
        if (to == null || to.isBlank()) {
            return;
        }
        String when = request.reattemptOn() == null ? "We will contact you to arrange a new time."
                : "We will try again on " + request.reattemptOn() + ".";
        var mail = EmailTemplates.notice("We could not deliver " + shipment.getShipmentNumber(),
                "Delivery attempt unsuccessful",
                "Our driver could not complete delivery of shipment " + shipment.getShipmentNumber()
                        + " (" + request.reason().name().toLowerCase().replace('_', ' ') + "). " + when,
                null, null);
        publisher.publishEvent(new HtmlEmailRequestedEvent(
                "ndr-customer", to, mail.subject(), mail.html(), mail.text()));
    }

    // ---- COD ----

    @Transactional
    public CodResponse setCod(Authentication auth, Long shipmentId, BigDecimal amount) {
        User actor = actor(auth);
        Shipment shipment = ownShipment(actor, shipmentId);
        if (shipment.getStatus() == ShipmentStatus.CANCELLED) {
            throw new IllegalArgumentException("Cancelled shipments cannot have cash on delivery");
        }
        CodEntry entry = cod.findByShipment(shipment).orElseGet(() -> {
            CodEntry created = new CodEntry();
            created.setShipment(shipment);
            created.setCompany(actor.getCompany());
            return created;
        });
        if (entry.getCollectedAt() != null) {
            throw new IllegalArgumentException("Cash was already collected for this shipment");
        }
        entry.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        return CodResponse.from(cod.save(entry));
    }

    @Transactional
    public CodResponse collect(Authentication auth, Long shipmentId) {
        User actor = actor(auth);
        Driver driver = driverOf(actor);
        Shipment shipment = ownShipment(actor, shipmentId);
        requireAssignedTo(shipment, driver);
        CodEntry entry = cod.findByShipment(shipment)
                .orElseThrow(() -> new IllegalArgumentException("This shipment has no cash on delivery"));
        if (entry.getCollectedAt() != null) {
            throw new IllegalArgumentException("Cash was already recorded as collected");
        }
        entry.setDriver(driver);
        entry.setCollectedAt(Instant.now());
        return CodResponse.from(entry);
    }

    @Transactional(readOnly = true)
    public List<CodResponse> codList(Authentication auth) {
        return cod.findAllByCompanyOrderByIdDesc(actor(auth).getCompany()).stream()
                .map(CodResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<CodResponse> myCashInHand(Authentication auth) {
        Driver driver = driverOf(actor(auth));
        return cod.findAllByDriverAndCollectedAtNotNullAndHandedOverAtNullOrderByIdDesc(driver).stream()
                .map(CodResponse::from).toList();
    }

    @Transactional
    public CodResponse handOver(Authentication auth, Long id) {
        CodEntry entry = ownCod(auth, id);
        if (entry.getCollectedAt() == null) {
            throw new IllegalArgumentException("Cash has not been collected yet");
        }
        if (entry.getHandedOverAt() == null) {
            entry.setHandedOverAt(Instant.now());
        }
        return CodResponse.from(entry);
    }

    @Transactional
    public CodResponse remit(Authentication auth, Long id, String reference) {
        // Row lock: concurrent remits serialise, so exactly one records the
        // remittance and the other conflicts instead of overwriting it.
        CodEntry entry = ownCodForUpdate(auth, id);
        if (entry.getRemittedAt() != null) {
            throw new DataConflictException("Cash was already remitted for this shipment");
        }
        if (entry.getHandedOverAt() == null) {
            throw new IllegalArgumentException("Record the driver's cash handover first");
        }
        entry.setRemittedAt(Instant.now());
        entry.setRemittanceRef(reference.trim());
        return CodResponse.from(entry);
    }

    private CodEntry ownCod(Authentication auth, Long id) {
        Company company = actor(auth).getCompany();
        return cod.findById(id).filter(e -> e.getCompany().getId().equals(company.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("COD entry not found"));
    }

    private CodEntry ownCodForUpdate(Authentication auth, Long id) {
        Company company = actor(auth).getCompany();
        return cod.findByIdForUpdate(id)
                .filter(e -> e.getCompany().getId().equals(company.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("COD entry not found"));
    }

    // ---- rate cards ----

    @Transactional(readOnly = true)
    public List<RateCardResponse> rateCards(Authentication auth) {
        return rateCards.findAllByCompanyOrderByMaxWeightKgAscIdAsc(actor(auth).getCompany()).stream()
                .map(RateCardResponse::from).toList();
    }

    @Transactional
    public RateCardResponse saveRateCard(Authentication auth, Long id, RateCardRequest request) {
        Company company = actor(auth).getCompany();
        RateCard card = id == null ? new RateCard()
                : rateCards.findByIdAndCompany(id, company)
                        .orElseThrow(() -> new ResourceNotFoundException("Rate card not found"));
        card.setCompany(company);
        card.setName(request.name().trim());
        card.setMaxWeightKg(request.maxWeightKg());
        card.setBaseCharge(request.baseCharge());
        card.setPerKg(request.perKg());
        card.setPerKm(request.perKm());
        card.setActive(request.active());
        return RateCardResponse.from(rateCards.save(card));
    }

    @Transactional
    public void deleteRateCard(Authentication auth, Long id) {
        Company company = actor(auth).getCompany();
        rateCards.delete(rateCards.findByIdAndCompany(id, company)
                .orElseThrow(() -> new ResourceNotFoundException("Rate card not found")));
    }

    @Transactional(readOnly = true)
    public QuoteResponse quote(Authentication auth, QuoteRequest request) {
        RateCard card = rateCards.findAllByCompanyOrderByMaxWeightKgAscIdAsc(actor(auth).getCompany())
                .stream().filter(RateCard::isActive)
                .filter(c -> c.getMaxWeightKg() == null
                        || c.getMaxWeightKg().compareTo(request.weightKg()) >= 0)
                .min(Comparator.comparing(c -> c.getMaxWeightKg() == null
                        ? new BigDecimal("999999") : c.getMaxWeightKg()))
                .orElseThrow(() -> new IllegalArgumentException("No rate card covers this weight"));
        BigDecimal charge = card.getBaseCharge()
                .add(card.getPerKg().multiply(request.weightKg()))
                .add(card.getPerKm().multiply(request.distanceKm()))
                .setScale(2, RoundingMode.HALF_UP);
        return new QuoteResponse(card.getId(), card.getName(), charge);
    }

    // ---- helpers ----

    private User actor(Authentication auth) {
        return users.findByEmailIgnoreCase(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Driver driverOf(User user) {
        if (user.getDriver() == null) {
            throw new IllegalArgumentException("This account is not linked to a driver");
        }
        return user.getDriver();
    }

    private Shipment ownShipment(User actor, Long id) {
        return shipments.findByIdAndCompany(id, actor.getCompany())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
    }

    private void requireAssignedTo(Shipment shipment, Driver driver) {
        if (shipment.getAssignedDriver() == null
                || !shipment.getAssignedDriver().getId().equals(driver.getId())) {
            throw new ResourceNotFoundException("Shipment not found");
        }
    }
}
