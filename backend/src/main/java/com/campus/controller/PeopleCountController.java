package com.campus.controller;

import com.campus.common.Result;
import com.campus.service.ClassroomService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/peoplecount")
public class PeopleCountController {
    @Autowired
    private ClassroomService classroomService;

    @GetMapping
    public Result<Map<String, Object>> getPeopleCount(@RequestParam String roomNumber) {
        try {
            Integer count = classroomService.getPeopleCount(roomNumber);
            Map<String, Object> result = new HashMap<>();
            result.put("roomNumber", roomNumber);
            result.put("count", count);
            result.put("timestamp", System.currentTimeMillis());
            return Result.success(result);
        } catch (Exception e) {
            Map<String, Object> result = new HashMap<>();
            result.put("roomNumber", roomNumber);
            result.put("count", null);
            result.put("error", e.getMessage());
            return Result.error(503, "人数数据暂不可用");
        }
    }
}
