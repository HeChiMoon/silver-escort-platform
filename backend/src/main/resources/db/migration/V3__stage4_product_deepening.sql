CREATE TABLE order_messages (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    sender_user_id BIGINT NOT NULL,
    sender_role VARCHAR(16) NOT NULL,
    message_type VARCHAR(24) NOT NULL,
    content VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (order_id) REFERENCES escort_orders(id),
    FOREIGN KEY (sender_user_id) REFERENCES users(id)
);

CREATE INDEX idx_order_messages_order_id_id ON order_messages (order_id, id);

CREATE TABLE order_dispute_evidences (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    uploader_user_id BIGINT NOT NULL,
    uploader_role VARCHAR(16) NOT NULL,
    photo_url VARCHAR(512) NOT NULL,
    photo_sha256 VARCHAR(64) NULL,
    caption VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (order_id) REFERENCES escort_orders(id),
    FOREIGN KEY (uploader_user_id) REFERENCES users(id)
);

CREATE INDEX idx_dispute_evidences_order_id ON order_dispute_evidences (order_id);
