package com.manzilflow.shipment.service;

import java.time.Year;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ShipmentNumberGenerator {

    private final JdbcTemplate jdbcTemplate;

    public ShipmentNumberGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String next() {
        Long sequence = jdbcTemplate.queryForObject(
                "SELECT nextval('shipment_number_seq')", Long.class);
        return "SHP-" + Year.now().getValue() + String.format("%04d", sequence);
    }
}
