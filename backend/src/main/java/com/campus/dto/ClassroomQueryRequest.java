package com.campus.dto;

import lombok.Data;

@Data
public class ClassroomQueryRequest {
    private String campus;
    private String building;
    private Integer floor;
    private Integer minCapacity;
}
