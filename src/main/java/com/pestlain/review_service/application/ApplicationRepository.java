package com.pestlain.review_service.application;

import com.pestlain.review_service.auth.user.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {
    Optional<Application> findByIdAndUserId(UUID id, UUID userId);
    List<Application> findAllByUserId(UUID userId);
    List<Application> findALLByStatus(ApplicationStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE Application a SET a.status = :status,
            a.decidedBy = :employee,
            a.rejectReason = :reason
            WHERE a.id = :id
            AND a.status = :currentStatus
            """
    )
    int decide(
            @Param("id") UUID id,
            @Param("status") ApplicationStatus status,
            @Param("employee") User employee,
            @Param("reason") String reason,
            @Param("currentStatus") ApplicationStatus currentStatus
    );
}
