CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
    `username` VARCHAR(50) NOT NULL UNIQUE,
    `password` VARCHAR(100) NOT NULL,
    `phone` VARCHAR(20),
    `role` VARCHAR(20) NOT NULL DEFAULT 'USER',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `classroom` (
    `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
    `room_number` VARCHAR(20) NOT NULL UNIQUE,
    `building` VARCHAR(50) NOT NULL,
    `floor` INT NOT NULL,
    `capacity` INT NOT NULL,
    `campus` VARCHAR(20) NOT NULL,
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_building (building),
    INDEX idx_campus (campus),
    INDEX idx_floor (floor)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `reservation` (
    `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `classroom_id` BIGINT NOT NULL,
    `start_time` DATETIME NOT NULL,
    `end_time` DATETIME NOT NULL,
    `purpose` VARCHAR(200),
    `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_id (user_id),
    INDEX idx_classroom_id (classroom_id),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `timetable` (
    `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
    `classroom_id` BIGINT NOT NULL,
    `course_name` VARCHAR(100) NOT NULL,
    `day_of_week` INT NOT NULL COMMENT '1-7 表示周一到周日',
    `time_slot` INT NOT NULL COMMENT '1-5 表示第1-5节课',
    `teacher` VARCHAR(50),
    `week_range` VARCHAR(20) COMMENT '如:1-16 表示第1-16周',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_classroom_id (classroom_id),
    INDEX idx_day_of_week (day_of_week),
    INDEX idx_time_slot (time_slot)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `real_time_usage` (
    `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
    `classroom_id` BIGINT NOT NULL UNIQUE,
    `current_count` INT DEFAULT 0,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_classroom_id (classroom_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS camera (id BIGINT PRIMARY KEY AUTO_INCREMENT,classroom_id BIGINT NOT NULL,camera_url VARCHAR(255),status VARCHAR(20) DEFAULT 'ACTIVE',last_count INT DEFAULT 0,last_update_time DATETIME,create_time DATETIME DEFAULT CURRENT_TIMESTAMP,update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP);
