package com.campus.dto;

import lombok.Data;

@Data
public class ReservationRequest {
    private Long classroomId;
    private String startTime;
    private String endTime;
    private String purpose;
}
