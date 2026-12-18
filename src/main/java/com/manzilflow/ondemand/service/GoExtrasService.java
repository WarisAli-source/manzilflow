package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoOrderProof;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoOrderProofRepository;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class GoExtrasService {

    private static final long MAX_PROOF_BYTES = 3L * 1024 * 1024;
    private static final BigDecimal MAX_TIP = BigDecimal.valueOf(500);

    private final GoOrderRepository orders;
    private final GoOrderProofRepository proofs;
    private final CustomerRepository customers;
    private final UserRepository users;
    private final DriverRepository drivers;

    public GoExtrasService(GoOrderRepository orders, GoOrderProofRepository proofs,
                           CustomerRepository customers, UserRepository users, DriverRepository drivers) {
        this.orders = orders;
        this.proofs = proofs;
        this.customers = customers;
        this.users = users;
        this.drivers = drivers;
    }

    public record Extras(BigDecimal cancelFee, BigDecimal tip, boolean hasProof, BigDecimal total) {}

    public record Stats(long total, long open, long active, long delivered, long cancelled, long onlineDrivers,
                        BigDecimal revenue, BigDecimal commission, double cancellationRate, long last24h) {}

    private GoOrder customerOrder(Authentication auth, Long id) {
        var customer = customers.findByPhoneNumber(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return orders.findByIdAndCustomerIdForUpdate(id, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    private GoOrder driverOrder(Authentication auth, Long id) {
        var driver = users.findByEmailIgnoreCase(auth.getName()).map(u -> u.getDriver())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found"));
        return orders.findByIdForUpdate(id)
                .filter(o -> o.getDriver() != null && o.getDriver().getId().equals(driver.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Job not found"));
    }

    @Transactional(readOnly = true)
    public Extras extras(Authentication auth, Long id) {
        var customer = customers.findByPhoneNumber(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        GoOrder o = orders.findById(id).filter(x -> x.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return new Extras(o.getCancelFee(), o.getTip(), proofs.existsByOrderId(id), o.getFare().add(o.getTip()).add(o.getCancelFee()));
    }

    @Transactional
    public Extras tip(Authentication auth, Long id, BigDecimal amount) {
        GoOrder o = customerOrder(auth, id);
        if (o.getStatus() != GoStatus.DELIVERED) throw new IllegalArgumentException("You can tip after delivery");
        if (o.getTip().signum() > 0) throw new DataConflictException("You already tipped this driver");
        if (amount == null || amount.signum() <= 0 || amount.compareTo(MAX_TIP) > 0) {
            throw new IllegalArgumentException("Tip must be between 1 and 500");
        }
        o.setTip(amount.setScale(2, java.math.RoundingMode.HALF_UP));
        return new Extras(o.getCancelFee(), o.getTip(), proofs.existsByOrderId(id), o.getFare().add(o.getTip()).add(o.getCancelFee()));
    }

    @Transactional
    public void uploadProof(Authentication auth, Long id, MultipartFile file) {
        GoOrder o = driverOrder(auth, id);
        if (o.getStatus() != GoStatus.PICKED_UP && o.getStatus() != GoStatus.DELIVERED) {
            throw new IllegalArgumentException("Upload the photo after pickup");
        }
        String type = file.getContentType();
        if (type == null || !(type.equals("image/jpeg") || type.equals("image/png") || type.equals("image/webp"))) {
            throw new IllegalArgumentException("Photo must be a JPEG, PNG or WebP image");
        }
        if (file.isEmpty() || file.getSize() > MAX_PROOF_BYTES) throw new IllegalArgumentException("Photo must be under 3 MB");
        GoOrderProof proof = proofs.findByOrderId(id).orElseGet(() -> {
            GoOrderProof p = new GoOrderProof();
            p.setOrderId(id);
            return p;
        });
        try {
            proof.setData(file.getBytes());
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Could not read the photo");
        }
        proof.setContentType(type);
        proofs.save(proof);
    }

    @Transactional(readOnly = true)
    public GoOrderProof proofForCustomer(Authentication auth, Long id) {
        var customer = customers.findByPhoneNumber(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
        orders.findById(id).filter(x -> x.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
        return proofs.findByOrderId(id).orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
    }

    @Transactional(readOnly = true)
    public Stats stats() {
        long total = 0, open = 0, active = 0, delivered = 0, cancelled = 0, last24h = 0;
        BigDecimal revenue = BigDecimal.ZERO, commission = BigDecimal.ZERO;
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        for (GoOrder o : orders.findAll()) {
            total++;
            if (o.getCreatedAt().isAfter(since)) last24h++;
            switch (o.getStatus()) {
                case REQUESTED -> open++;
                case ASSIGNED, PICKED_UP -> active++;
                case DELIVERED -> {
                    delivered++;
                    revenue = revenue.add(o.getFare());
                    if (o.getCommission() != null) commission = commission.add(o.getCommission());
                }
                case CANCELLED -> cancelled++;
            }
        }
        double rate = total == 0 ? 0 : (double) cancelled / total;
        return new Stats(total, open, active, delivered, cancelled, drivers.findAllByGoOnlineTrue().size(), revenue, commission, rate, last24h);
    }
}
