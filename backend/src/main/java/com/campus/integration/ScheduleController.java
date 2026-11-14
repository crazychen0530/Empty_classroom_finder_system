package com.campus.integration;
import com.campus.common.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
@RestController
public class ScheduleController {
    @Autowired private JdbcTemplate jdbc;
    @GetMapping("/api/schedule/events")
    public Result<?> events(@RequestParam String date,@RequestParam(defaultValue="")String roomNumber){
        LocalDate day=LocalDate.parse(date);
        return Result.success(jdbc.queryForList("SELECT e.id,c.room_number AS roomNumber,c.building,r.course_name AS courseName,r.teacher,e.start_time AS startTime,e.end_time AS endTime FROM schedule_event e JOIN schedule_rule r ON r.id=e.rule_id JOIN classroom c ON c.id=e.classroom_id WHERE e.start_time>=? AND e.start_time<? AND (?='' OR c.room_number=?) ORDER BY e.start_time,c.room_number LIMIT 2000",day.toString(),day.plusDays(1).toString(),roomNumber,roomNumber));
    }
}
