package com.pestlain.review_service;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.proxy.HibernateProxy;

import java.time.Instant;
import java.util.UUID;

@Entity
@NoArgsConstructor
@Table(name = "users")
@Setter
@Getter
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(nullable = false, unique = true)
    String username;

    @Column(nullable = false)
    String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    UserStatus role;

    @CreationTimestamp
    @Column(nullable = false)
    Instant createdAt;


    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof User user)) {
            return false;
        }
        UUID currentId = persistentId(this);
        return currentId != null && currentId.equals(persistentId(user));
    }

    @Override
    public final int hashCode() {
        return User.class.hashCode();
    }

    private static UUID persistentId(User user) {
        var initializer = HibernateProxy.extractLazyInitializer(user);
        return initializer == null ? user.id : (UUID) initializer.getInternalIdentifier();
    }
}
