package com.campus.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Timetable {
    private Long id;
    private Long classroomId;
    private String courseName;
    private Integer dayOfWeek;
    private Integer timeSlot;
    private String teacher;
    private String weekRange;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private String classroomName;
    private String classroomNumber;
    private String building;
    private Integer floor;
}
