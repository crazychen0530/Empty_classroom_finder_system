package com.campus.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Reservation {
    private Long id;
    private Long userId;
    private Long classroomId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String purpose;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private String username;
    private String roomNumber;
    private String building;
}
