CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    wechat_openid VARCHAR(128) NULL,
    display_name VARCHAR(64) NOT NULL,
    phone_masked VARCHAR(32) NULL,
    role VARCHAR(16) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_wechat_openid UNIQUE (wechat_openid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE escort_profiles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    real_name VARCHAR(64) NOT NULL,
    id_card_masked VARCHAR(32) NOT NULL,
    certificate_no VARCHAR(64) NOT NULL,
    certificate_photo_url VARCHAR(512) NULL,
    service_area VARCHAR(128) NOT NULL,
    audit_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    audit_remark VARCHAR(500) NULL,
    audited_by BIGINT NULL,
    audited_at DATETIME NULL,
    completed_orders INT NOT NULL DEFAULT 0,
    rating_avg DECIMAL(3, 2) NOT NULL DEFAULT 5.00,
    rating_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_escort_profiles_user_id UNIQUE (user_id),
    CONSTRAINT fk_escort_profiles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_escort_profiles_auditor FOREIGN KEY (audited_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE elder_profiles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    family_user_id BIGINT NOT NULL,
    name VARCHAR(64) NOT NULL,
    age INT NOT NULL,
    phone VARCHAR(32) NOT NULL,
    phone_masked VARCHAR(32) NOT NULL,
    emergency_contact_name VARCHAR(64) NOT NULL,
    emergency_contact_phone VARCHAR(32) NOT NULL,
    care_tags VARCHAR(255) NULL,
    mobility_note VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_elder_profiles_family_user FOREIGN KEY (family_user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE escort_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(64) NOT NULL,
    family_user_id BIGINT NOT NULL,
    elder_id BIGINT NOT NULL,
    escort_user_id BIGINT NULL,
    hospital_name VARCHAR(128) NOT NULL,
    hospital_campus VARCHAR(128) NULL,
    department_name VARCHAR(128) NOT NULL,
    package_type VARCHAR(32) NOT NULL,
    appointment_time DATETIME NOT NULL,
    service_note VARCHAR(500) NULL,
    base_amount DECIMAL(10, 2) NOT NULL,
    extra_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(10, 2) NOT NULL,
    status VARCHAR(32) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    accepted_at DATETIME NULL,
    arrived_at DATETIME NULL,
    started_at DATETIME NULL,
    completed_at DATETIME NULL,
    cancelled_at DATETIME NULL,
    cancel_reason VARCHAR(500) NULL,
    rating_score INT NULL,
    rating_comment VARCHAR(500) NULL,
    rated_at DATETIME NULL,
    dispute_reason VARCHAR(500) NULL,
    dispute_resolution VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_escort_orders_order_no UNIQUE (order_no),
    CONSTRAINT fk_escort_orders_family FOREIGN KEY (family_user_id) REFERENCES users (id),
    CONSTRAINT fk_escort_orders_elder FOREIGN KEY (elder_id) REFERENCES elder_profiles (id),
    CONSTRAINT fk_escort_orders_escort FOREIGN KEY (escort_user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE order_milestones (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    milestone_type VARCHAR(32) NOT NULL,
    actor_user_id BIGINT NOT NULL,
    photo_url VARCHAR(512) NULL,
    photo_sha256 VARCHAR(64) NULL,
    remark VARCHAR(500) NULL,
    occurred_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_order_milestones_order_type UNIQUE (order_id, milestone_type),
    CONSTRAINT fk_order_milestones_order FOREIGN KEY (order_id) REFERENCES escort_orders (id),
    CONSTRAINT fk_order_milestones_actor FOREIGN KEY (actor_user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE custody_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    item_type VARCHAR(32) NOT NULL,
    item_name VARCHAR(128) NOT NULL,
    description VARCHAR(500) NULL,
    status VARCHAR(32) NOT NULL,
    handover_code VARCHAR(32) NULL,
    handover_code_expires_at DATETIME NULL,
    handover_photo_url VARCHAR(512) NULL,
    handover_photo_sha256 VARCHAR(64) NULL,
    handover_confirmed_at DATETIME NULL,
    handover_confirmed_by BIGINT NULL,
    return_code VARCHAR(32) NULL,
    return_code_expires_at DATETIME NULL,
    return_photo_url VARCHAR(512) NULL,
    return_photo_sha256 VARCHAR(64) NULL,
    return_confirmed_at DATETIME NULL,
    return_confirmed_by BIGINT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_custody_items_order FOREIGN KEY (order_id) REFERENCES escort_orders (id),
    CONSTRAINT fk_custody_items_handover_by FOREIGN KEY (handover_confirmed_by) REFERENCES users (id),
    CONSTRAINT fk_custody_items_return_by FOREIGN KEY (return_confirmed_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE custody_chain_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    seq_no INT NOT NULL,
    action VARCHAR(32) NOT NULL,
    actor_user_id BIGINT NOT NULL,
    photo_sha256 VARCHAR(64) NULL,
    payload_summary VARCHAR(1000) NOT NULL,
    prev_hash VARCHAR(64) NOT NULL,
    current_hash VARCHAR(64) NOT NULL,
    recorded_at_ms BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_custody_chain_order_seq UNIQUE (order_id, seq_no),
    CONSTRAINT fk_custody_chain_order FOREIGN KEY (order_id) REFERENCES escort_orders (id),
    CONSTRAINT fk_custody_chain_item FOREIGN KEY (item_id) REFERENCES custody_items (id),
    CONSTRAINT fk_custody_chain_actor FOREIGN KEY (actor_user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE order_extra_charges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    requested_by BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    amount DECIMAL(10, 2) NOT NULL,
    evidence_photo_url VARCHAR(512) NULL,
    status VARCHAR(16) NOT NULL,
    reviewed_by BIGINT NULL,
    review_remark VARCHAR(500) NULL,
    reviewed_at DATETIME NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_extra_charges_order FOREIGN KEY (order_id) REFERENCES escort_orders (id),
    CONSTRAINT fk_extra_charges_requester FOREIGN KEY (requested_by) REFERENCES users (id),
    CONSTRAINT fk_extra_charges_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE order_alerts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    alert_type VARCHAR(32) NOT NULL,
    alert_key VARCHAR(128) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    message VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL,
    handled_by BIGINT NULL,
    handled_note VARCHAR(500) NULL,
    handled_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_order_alerts_alert_key UNIQUE (alert_key),
    CONSTRAINT fk_order_alerts_order FOREIGN KEY (order_id) REFERENCES escort_orders (id),
    CONSTRAINT fk_order_alerts_handler FOREIGN KEY (handled_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    trace_id VARCHAR(64) NULL,
    actor_user_id BIGINT NULL,
    actor_role VARCHAR(16) NULL,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(64) NULL,
    detail VARCHAR(1000) NULL,
    client_ip VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE idempotency_records (
    id BIGINT NOT NULL AUTO_INCREMENT,
    idempotency_key VARCHAR(128) NOT NULL,
    user_id BIGINT NOT NULL,
    request_path VARCHAR(255) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INT NULL,
    response_body TEXT NULL,
    status VARCHAR(16) NOT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_idempotency_user_path_key UNIQUE (user_id, request_path, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_escort_profiles_audit_status ON escort_profiles (audit_status);
CREATE INDEX idx_elder_profiles_family_user_id ON elder_profiles (family_user_id);
CREATE INDEX idx_escort_orders_family_user_id ON escort_orders (family_user_id);
CREATE INDEX idx_escort_orders_escort_user_id ON escort_orders (escort_user_id);
CREATE INDEX idx_escort_orders_status ON escort_orders (status);
CREATE INDEX idx_escort_orders_appointment_time ON escort_orders (appointment_time);
CREATE INDEX idx_custody_items_order_id ON custody_items (order_id);
CREATE INDEX idx_custody_chain_logs_item_id ON custody_chain_logs (item_id);
CREATE INDEX idx_order_extra_charges_order_id ON order_extra_charges (order_id);
CREATE INDEX idx_order_alerts_order_id ON order_alerts (order_id);
CREATE INDEX idx_order_alerts_status ON order_alerts (status);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at);
CREATE INDEX idx_audit_logs_actor_user_id ON audit_logs (actor_user_id);
