package com.manzilflow.customer.service;

import java.util.List;

import com.manzilflow.customer.dto.response.CustomerShipmentResponse;
import com.manzilflow.customer.dto.response.CustomerShipmentTimelineItem;
import com.manzilflow.shipment.dto.response.DriverLocationResponse;
import com.manzilflow.shipment.dto.response.ShipmentTrackingResponse;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.repository.DriverLocationRepository;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.shipment.repository.ShipmentStatusHistoryRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.manzilflow.common.exception.ResourceNotFoundException;

@Service
public class CustomerPortalService {
    private final ShipmentRepository shipmentRepository;
    private final ShipmentStatusHistoryRepository historyRepository;
    private final DriverLocationRepository locationRepository;
    private final CustomerDeliveryOtpService deliveryOtpService;
    private final CustomerAccountService customerAccountService;

    public CustomerPortalService(ShipmentRepository shipmentRepository,
                                 ShipmentStatusHistoryRepository historyRepository,
                                 DriverLocationRepository locationRepository,
                                 CustomerDeliveryOtpService deliveryOtpService,
                                 CustomerAccountService customerAccountService) {
        this.shipmentRepository = shipmentRepository;
        this.historyRepository = historyRepository;
        this.locationRepository = locationRepository;
        this.deliveryOtpService = deliveryOtpService;
        this.customerAccountService = customerAccountService;
    }

    @Transactional
    public List<CustomerShipmentResponse> shipments(Authentication authentication) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        customerAccountService.autoLinkCustomerShipments(customer);
        return shipmentRepository.findAllByCustomerOrderByCreatedAtDesc(customer).stream()
                .map(this::response)
                .toList();
    }

    @Transactional
    public CustomerShipmentResponse shipment(Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        customerAccountService.autoLinkCustomerShipment(customer, id);
        Shipment shipment = shipmentRepository.findByIdAndCustomer_Id(id, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        return response(shipment);
    }

    @Transactional
    public ShipmentTrackingResponse shipmentTracking(Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        customerAccountService.autoLinkCustomerShipment(customer, id);
        Shipment shipment = shipmentRepository.findByIdAndCustomer_Id(id, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found"));
        List<DriverLocationResponse> locations = locationRepository
                .findTop100ByShipmentOrderByRecordedAtDescIdDesc(shipment).stream()
                .map(DriverLocationResponse::from)
                .toList();
        return ShipmentTrackingResponse.from(shipment,
                historyRepository.findAllByShipmentOrderByChangedAtAscIdAsc(shipment),
                locations);
    }

    @Transactional
    public void resendDeliveryOtp(Authentication authentication, Long id) {
        Customer customer = customerAccountService.currentCustomer(authentication);
        deliveryOtpService.resend(customer, id);
    }

    private CustomerShipmentResponse response(Shipment shipment) {
        var otp = deliveryOtpService.getActiveCode(shipment);
        List<CustomerShipmentTimelineItem> timeline = historyRepository
                .findAllByShipmentOrderByChangedAtAscIdAsc(shipment).stream()
                .map(CustomerShipmentTimelineItem::from).toList();
        return CustomerShipmentResponse.from(shipment, timeline,
                otp == null ? null : otp.code(), otp == null ? null : otp.expiresAt());
    }
}
