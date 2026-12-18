package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.time.Instant;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Testing aid so a driver can be "moved" without travelling. Off unless app.go.test-tools-enabled=true,
 * and always limited to super admins by the controller.
 */
@Service
public class GoTestToolsService {

    private final boolean enabled;
    private final DriverRepository drivers;
    private final GoOrderRepository orders;

    public GoTestToolsService(@Value("${app.go.test-tools-enabled:false}") boolean enabled,
                              DriverRepository drivers, GoOrderRepository orders) {
        this.enabled = enabled;
        this.drivers = drivers;
        this.orders = orders;
    }

    public boolean enabled() {
        return enabled;
    }

    @Transactional
    public void pinLocation(Long driverId, BigDecimal lat, BigDecimal lng) {
        Driver driver = load(driverId);
        driver.setGoLocationPinned(true);
        driver.setGoLat(lat);
        driver.setGoLng(lng);
        driver.setGoLocationAt(Instant.now());
        // Move the customer's map dot on any job this driver is working.
        orders.findAllByDriverAndStatusInOrderByIdDesc(driver, GoDispatchPolicy.ACTIVE).forEach(order -> {
            order.setDriverLat(lat);
            order.setDriverLng(lng);
            order.setDriverLocationAt(Instant.now());
        });
    }

    @Transactional
    public void releaseLocation(Long driverId) {
        load(driverId).setGoLocationPinned(false);
    }

    public record Point(Long orderId, String status, String pickupAddress, String dropAddress,
                        BigDecimal pickupLat, BigDecimal pickupLng, BigDecimal dropLat, BigDecimal dropLng) {}

    public record DriverState(BigDecimal latitude, BigDecimal longitude, boolean pinned, Point activeOrder, java.util.List<Point> openRequests) {}

    /** Where the driver is now, the job they are on, and the open requests, so the UI can suggest nearby places. */
    @Transactional(readOnly = true)
    public DriverState state(Long driverId) {
        Driver driver = load(driverId);
        Point active = orders.findAllByDriverAndStatusInOrderByIdDesc(driver, GoDispatchPolicy.ACTIVE).stream()
                .findFirst().map(this::point).orElse(null);
        var open = orders.findTop50ByStatusOrderByIdAsc(GoStatus.REQUESTED).stream().limit(5).map(this::point).toList();
        return new DriverState(driver.getGoLat(), driver.getGoLng(), driver.isGoLocationPinned(), active, open);
    }

    private Point point(com.manzilflow.ondemand.entity.GoOrder o) {
        return new Point(o.getId(), o.getStatus().name(), o.getPickupAddress(), o.getDropAddress(),
                o.getPickupLat(), o.getPickupLng(), o.getDropLat(), o.getDropLng());
    }

    private Driver load(Long driverId) {
        if (!enabled) throw new ResourceNotFoundException("Not found");
        return drivers.findById(driverId).orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
    }
}
