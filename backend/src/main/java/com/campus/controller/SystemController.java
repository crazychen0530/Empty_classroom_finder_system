package com.campus.controller;
import com.campus.common.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
public class SystemController {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RedisTemplate<String, String> redis;
    @GetMapping("/api/system/status")
    public Result<Map<String, Object>> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("backend", "UP");
        try {
            result.put("classroomCount", jdbc.queryForObject("SELECT COUNT(*) FROM classroom", Integer.class));
            result.put("mysql", "UP");
            result.put("scheduleRules", jdbc.queryForObject("SELECT COUNT(*) FROM schedule_rule", Integer.class));
            result.put("detectors", jdbc.queryForList("SELECT c.room_number AS roomNumber, d.last_count AS count, d.last_seen AS lastSeen, (d.enabled=1 AND d.last_seen >= DATE_SUB(NOW(), INTERVAL 120 SECOND)) AS online FROM detector_device d JOIN classroom c ON c.id=d.classroom_id ORDER BY d.last_seen DESC LIMIT 20"));
        } catch (Exception e) { result.put("mysql", "DOWN"); result.put("detectors", List.of()); }
        try (var connection = redis.getConnectionFactory().getConnection()) {
            result.put("redis", "PONG".equals(connection.ping()) ? "UP" : "DOWN");
        } catch (Exception e) { result.put("redis", "DOWN"); }
        result.put("freshnessSeconds", 120);
        return Result.success(result);
    }
}
