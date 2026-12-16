package com.pestlain.review_service.application;

import com.pestlain.review_service.auth.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.proxy.HibernateProxy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "application")
@Getter
public class Application {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String text;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private Integer month;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    ApplicationStatus status;

    @Column
    private String rejectReason;

    @Column(nullable = false)
    @CreationTimestamp
    private Instant createdAt;

    @Setter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;


    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Application application)) {
            return false;
        }
        UUID currentId = persistentId(this);
        return currentId != null && currentId.equals(persistentId(application));
    }

    @Override
    public final int hashCode() {
        return Application.class.hashCode();
    }

    private static UUID persistentId(Application application) {
        var initializer = HibernateProxy.extractLazyInitializer(application);
        return initializer == null ? application.id : (UUID) initializer.getInternalIdentifier();
    }
    public Application(User user, String text, BigDecimal amount, Integer month) {
        this.user = Objects.requireNonNull(user, "user");
        this.text = text;
        this.amount = amount;
        this.month = month;
        this.status = ApplicationStatus.SUBMITTED;
    }
}
