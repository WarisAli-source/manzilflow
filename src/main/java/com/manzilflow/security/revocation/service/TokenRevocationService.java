package com.manzilflow.security.revocation.service;

import java.time.Instant;

import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.revocation.entity.RevokedToken;
import com.manzilflow.security.revocation.repository.RevokedTokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenRevocationService {

    private final JwtService jwtService;
    private final RevokedTokenRepository revokedTokenRepository;

    public TokenRevocationService(JwtService jwtService,
                                  RevokedTokenRepository revokedTokenRepository) {
        this.jwtService = jwtService;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Transactional
    public void revoke(String token) {
        Instant expiresAt = jwtService.extractExpiration(token);
        if (expiresAt.isAfter(Instant.now())) {
            RevokedToken revokedToken = new RevokedToken();
            revokedToken.setTokenHash(jwtService.hashToken(token));
            revokedToken.setExpiresAt(expiresAt);
            revokedTokenRepository.save(revokedToken);
        }
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String token) {
        return revokedTokenRepository.existsById(jwtService.hashToken(token));
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void removeExpiredTokens() {
        revokedTokenRepository.deleteAllByExpiresAtBefore(Instant.now());
    }
}
