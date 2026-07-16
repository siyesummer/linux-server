CREATE DATABASE IF NOT EXISTS siye_chat
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

-- Replace this placeholder locally before executing. Never commit a real password.
CREATE USER IF NOT EXISTS 'siye_chat'@'127.0.0.1' IDENTIFIED BY 'REPLACE_WITH_REAL_PASSWORD';
CREATE USER IF NOT EXISTS 'siye_chat'@'localhost' IDENTIFIED BY 'REPLACE_WITH_REAL_PASSWORD';

GRANT ALL PRIVILEGES ON siye_chat.* TO 'siye_chat'@'127.0.0.1';
GRANT ALL PRIVILEGES ON siye_chat.* TO 'siye_chat'@'localhost';

FLUSH PRIVILEGES;

USE siye_chat;

CREATE TABLE IF NOT EXISTS chat_message (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    room_code VARCHAR(64) NOT NULL,
    message_id VARCHAR(64) NOT NULL,
    sender_id VARCHAR(64) DEFAULT NULL,
    client_ip VARCHAR(45) DEFAULT NULL,
    user_name VARCHAR(32) DEFAULT NULL,
    content TEXT NOT NULL,
    send_time VARCHAR(64) NOT NULL,
    type VARCHAR(16) NOT NULL DEFAULT 'USER',
    created_at VARCHAR(64) NOT NULL,
    UNIQUE KEY uk_chat_message_room_message_id (room_code, message_id),
    KEY idx_chat_message_room_id (room_code, id DESC),
    KEY idx_chat_message_client_ip (client_ip)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
