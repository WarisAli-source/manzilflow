package com.manzilflow.invoice.service;

import java.time.Year;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class InvoiceNumberGenerator {

    private final JdbcTemplate jdbcTemplate;

    public InvoiceNumberGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String next() {
        Long sequence = jdbcTemplate.queryForObject(
                "SELECT nextval('invoice_number_seq')", Long.class);
        return "INV-" + Year.now().getValue() + String.format("%04d", sequence);
    }
}
