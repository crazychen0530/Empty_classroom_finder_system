package com.campus.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Classroom {
    private Long id;
    private String roomNumber;
    private String building;
    private Integer floor;
    private Integer capacity;
    private String campus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer currentCount;
    private LocalDateTime countUpdatedAt;
    private boolean scheduleKnown;
    private Integer visitCount;
}
