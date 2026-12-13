package com.manzilflow.dashboard.service;


import com.manzilflow.dashboard.dto.response.AdminDashboardResponse;
import com.manzilflow.dashboard.dto.response.DispatcherDashboardResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.invoice.repository.InvoiceRepository;
import com.manzilflow.invoice.entity.PaymentStatus;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.repository.VehicleRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    private static final List<ShipmentStatus> ACTIVE_STATUSES = List.of(
            ShipmentStatus.CREATED,
            ShipmentStatus.ASSIGNED,
            ShipmentStatus.ACCEPTED,
            ShipmentStatus.PICKED_UP,
            ShipmentStatus.IN_TRANSIT,
            ShipmentStatus.OUT_FOR_DELIVERY
    );

    private final ShipmentRepository shipmentRepository;
    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;
    private final InvoiceRepository invoiceRepository;
    private final UserRepository userRepository;

    public DashboardService(ShipmentRepository shipmentRepository,
                            DriverRepository driverRepository,
                            VehicleRepository vehicleRepository,
                            InvoiceRepository invoiceRepository,
                            UserRepository userRepository) {
        this.shipmentRepository = shipmentRepository;
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
        this.invoiceRepository = invoiceRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public AdminDashboardResponse admin(Authentication authentication) {
        Company company = currentCompany(authentication);
        List<PaymentStatus> pendingStatuses = List.of(
                PaymentStatus.PENDING, PaymentStatus.PARTIALLY_PAID, PaymentStatus.OVERDUE);
        return new AdminDashboardResponse(
                shipmentRepository.countByCompany(company),
                shipmentRepository.countByCompanyAndStatusIn(company, ACTIVE_STATUSES),
                shipmentRepository.countByCompanyAndStatus(company, ShipmentStatus.DELIVERED),
                shipmentRepository.countByCompanyAndStatus(company, ShipmentStatus.CANCELLED),
                driverRepository.countByCompanyAndActiveTrue(company),
                vehicleRepository.countByCompanyAndActiveTrue(company),
                invoiceRepository.sumTotalAmountByCompany(company),
                invoiceRepository.sumTotalAmountByCompanyAndPaymentStatusIn(
                        company, pendingStatuses)
                        .subtract(invoiceRepository.sumPaymentsByCompanyAndPaymentStatusIn(
                                company, pendingStatuses)),
                invoiceRepository.countByCompanyAndPaymentStatusIn(company, pendingStatuses)
        );
    }

    @Transactional(readOnly = true)
    public DispatcherDashboardResponse dispatcher(Authentication authentication) {
        Company company = currentCompany(authentication);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant startOfToday = today.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant startOfTomorrow = today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        return new DispatcherDashboardResponse(
                shipmentRepository.countByCompanyAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        company, startOfToday, startOfTomorrow),
                shipmentRepository.countByCompanyAndStatus(company, ShipmentStatus.ASSIGNED),
                shipmentRepository.countByCompanyAndStatusIn(company,
                        List.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY)),
                shipmentRepository.countByCompanyAndStatusInAndEstimatedDeliveryDateBefore(
                        company, ACTIVE_STATUSES, today)
        );
    }

    private Company currentCompany(Authentication authentication) {
        User user = userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return user.getCompany();
    }
}
