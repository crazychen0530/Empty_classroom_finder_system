package com.campus.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class RealTimeUsage {
    private Long id;
    private Long classroomId;
    private Integer currentCount;
    private LocalDateTime updateTime;
}
