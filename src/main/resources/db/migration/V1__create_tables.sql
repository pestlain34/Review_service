CREATE TABLE users(
    id UUID  PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE application(
    id UUID  PRIMARY KEY DEFAULT gen_random_uuid(),
    text TEXT NOT NULL,
    user_id UUID NOT NULL,
    amount NUMERIC(15, 2) NOT NULL,
    status VARCHAR(255) NOT NULL,
    reject_reason TEXT,
    decided_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (decided_by) REFERENCES users(id)
);

INSERT INTO users(username, password_hash, role) VALUES('admin', '$2y$10$DNzakEOOisMnFDJEeel/QO4vQWvNBWCTWaTd0COsqQP570RCJ6GKe','ADMIN');
INSERT INTO users(username, password_hash, role) VALUES('user', '$2y$10$DNzakEOOisMnFDJEeel/QO4vQWvNBWCTWaTd0COsqQP570RCJ6GKe','USER');