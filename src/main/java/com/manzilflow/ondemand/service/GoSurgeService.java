package com.manzilflow.ondemand.service;

import java.math.BigDecimal;

import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.ondemand.entity.GoStatus;
import com.manzilflow.ondemand.repository.GoOrderRepository;
import org.springframework.stereotype.Component;

/** Demand pricing: when open requests clearly outnumber idle online drivers, fares rise a little. */
@Component
public class GoSurgeService {

    private static final long MIN_OPEN_FOR_SURGE = 3;

    private final GoOrderRepository orders;
    private final DriverRepository drivers;
    private final GoDispatchPolicy policy;

    public GoSurgeService(GoOrderRepository orders, DriverRepository drivers, GoDispatchPolicy policy) {
        this.orders = orders;
        this.drivers = drivers;
        this.policy = policy;
    }

    /** 1.00 normally, up to 1.50 under heavy demand. */
    public BigDecimal multiplier() {
        long open = orders.countByStatus(GoStatus.REQUESTED);
        if (open < MIN_OPEN_FOR_SURGE) return BigDecimal.ONE;
        var busy = policy.busyDriverIds();
        long idle = drivers.findAllByGoOnlineTrue().stream().filter(d -> !busy.contains(d.getId())).count();
        if (idle == 0) return BigDecimal.ONE; // nobody online to attract, so a higher price would only deter customers
        double ratio = (double) open / idle;
        if (ratio >= 3) return new BigDecimal("1.50");
        if (ratio >= 2) return new BigDecimal("1.30");
        if (ratio >= 1.5) return new BigDecimal("1.15");
        return BigDecimal.ONE;
    }
}
