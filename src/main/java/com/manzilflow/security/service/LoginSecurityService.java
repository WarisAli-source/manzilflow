package com.manzilflow.security.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.HexFormat;

import com.manzilflow.common.exception.RateLimitExceededException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginSecurityService {
    private static final int MAX_FAILURES = 5;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final JdbcTemplate jdbcTemplate;

    public LoginSecurityService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void assertAllowed(String username, String remoteAddress) {
        String key = key(username, remoteAddress);
        Integer locked = jdbcTemplate.queryForObject("""
                select count(*) from login_rate_limits
                where principal_hash = ? and locked_until > ?
                """, Integer.class, key, Timestamp.from(Instant.now()));
        if (locked != null && locked > 0) {
            throw new RateLimitExceededException("Too many login attempts; try again later");
        }
    }

    @Transactional
    public void recordFailure(String username, String remoteAddress) {
        Instant now = Instant.now();
        Instant windowFloor = now.minus(FAILURE_WINDOW);
        Instant lockedUntil = now.plus(LOCK_DURATION);
        jdbcTemplate.update("""
                insert into login_rate_limits
                    (principal_hash, failure_count, window_started_at, locked_until, updated_at)
                values (?, 1, ?, null, ?)
                on conflict (principal_hash) do update set
                    failure_count = case
                        when login_rate_limits.window_started_at <= ? then 1
                        else login_rate_limits.failure_count + 1
                    end,
                    window_started_at = case
                        when login_rate_limits.window_started_at <= ? then cast(? as timestamp)
                        else login_rate_limits.window_started_at
                    end,
                    locked_until = case
                        when (case
                            when login_rate_limits.window_started_at <= ? then 1
                            else login_rate_limits.failure_count + 1
                        end) >= ? then cast(? as timestamp)
                        else null
                    end,
                    updated_at = ?
                """,
                key(username, remoteAddress), Timestamp.from(now), Timestamp.from(now),
                Timestamp.from(windowFloor), Timestamp.from(windowFloor), Timestamp.from(now),
                Timestamp.from(windowFloor), MAX_FAILURES, Timestamp.from(lockedUntil),
                Timestamp.from(now));
    }

    @Transactional
    public void recordSuccess(String username, String remoteAddress) {
        jdbcTemplate.update("delete from login_rate_limits where principal_hash = ?",
                key(username, remoteAddress));
    }

    private String key(String username, String remoteAddress) {
        try {
            String value = username.trim().toLowerCase(java.util.Locale.ROOT)
                    + "|" + remoteAddress;
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
