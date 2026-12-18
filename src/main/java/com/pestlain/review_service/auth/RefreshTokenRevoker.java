package com.pestlain.review_service.auth;


import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenRevoker {
    private final RefreshTokenRepository refreshTokenRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeAllForUser(UUID userId){
        Instant now = Instant.now();
        refreshTokenRepository.findAllByUserIdAndRevokedAtIsNull(userId).forEach(token->token.setRevokedAt(now));

    }

}
