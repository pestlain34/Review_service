package com.pestlain.review_service.application;

import com.pestlain.review_service.auth.user.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {
    Optional<Application> findByIdAndUserId(UUID id, UUID userId);
    List<Application> findAllByUserId(UUID userId);

    UUID user(User user);
}
