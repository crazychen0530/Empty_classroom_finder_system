package com.campus.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Camera {
    private Long id;
    private Long classroomId;
    private String cameraUrl;
    private String status;
    private Integer lastCount;
    private LocalDateTime lastUpdateTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
