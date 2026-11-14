CREATE TABLE IF NOT EXISTS academic_term (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(100) NOT NULL,
 start_date DATE NOT NULL, weeks INT NOT NULL, config_json TEXT NOT NULL,
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS schedule_import (
 id VARCHAR(36) PRIMARY KEY, term_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
 filename VARCHAR(255) NOT NULL, payload LONGTEXT NOT NULL, state VARCHAR(20) DEFAULT 'PREVIEW',
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP, committed_at DATETIME NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS schedule_rule (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, term_id BIGINT NOT NULL, classroom_id BIGINT NOT NULL,
 course_name VARCHAR(200) NOT NULL, teacher VARCHAR(100), weekday INT NOT NULL,
 weeks_json VARCHAR(512) NOT NULL, start_time TIME NOT NULL, end_time TIME NOT NULL,
 fingerprint CHAR(64) NOT NULL, batch_id VARCHAR(36) NOT NULL,
 UNIQUE KEY uq_rule(term_id,fingerprint), INDEX idx_rule_term(term_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS schedule_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, rule_id BIGINT NOT NULL, classroom_id BIGINT NOT NULL,
 start_time DATETIME NOT NULL, end_time DATETIME NOT NULL,
 INDEX idx_event_room_time(classroom_id,start_time,end_time), INDEX idx_event_time(start_time,end_time),
 INDEX idx_event_rule(rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS detector_device (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, classroom_id BIGINT NOT NULL UNIQUE,
 name VARCHAR(100) NOT NULL, source_url VARCHAR(2048) NOT NULL,
 token_hash CHAR(64) NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 last_seen DATETIME NULL, last_count INT NULL,
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS detector_connection (
 device_id BIGINT PRIMARY KEY, encrypted_config TEXT NOT NULL,
 config_version BIGINT NOT NULL DEFAULT 1, heartbeat_at DATETIME NULL,
 stream_state VARCHAR(20) NOT NULL DEFAULT 'CONNECTING', error_code VARCHAR(40) NOT NULL DEFAULT '',
 last_captured BIGINT NULL, frame_width INT NULL, frame_height INT NULL,
 CONSTRAINT fk_detector_connection FOREIGN KEY(device_id) REFERENCES detector_device(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
