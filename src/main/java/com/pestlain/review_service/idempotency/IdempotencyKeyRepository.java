package com.pestlain.review_service.idempotency;

import com.pestlain.review_service.auth.user.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {
    Optional<IdempotencyKey> findByUserIdAndKeyValue(UUID userId, String keyValue);

    @Modifying(clearAutomatically = true)
    @Query("DELETE from IdempotencyKey ik WHERE ik.createdAt < :threshold")
    long deleteOlderThan(@Param("threshold") Instant threshold);

    UUID user(User user);
}
