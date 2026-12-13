package com.manzilflow.security.revocation.repository;

import java.time.Instant;

import com.manzilflow.security.revocation.entity.RevokedToken;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RevokedTokenRepository extends JpaRepository<RevokedToken, String> {
    long deleteAllByExpiresAtBefore(Instant instant);
}
