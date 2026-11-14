package com.campus.integration;
import com.campus.common.Result;
import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import javax.servlet.http.HttpServletRequest;
import java.util.*;

@RestController
@RequestMapping("/api/admin/integration")
public class IntegrationController {
    @Autowired private ScheduleImportService schedules;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @GetMapping("/terms") public Result<?> terms(){return Result.success(jdbc.queryForList("SELECT * FROM academic_term ORDER BY start_date DESC"));}
    @PostMapping("/terms") public Result<?> term(@RequestBody JsonNode config) throws Exception{return Result.success(schedules.saveTerm(null,config));}
    @PutMapping("/terms/{id}") public Result<?> term(@PathVariable Long id,@RequestBody JsonNode config)throws Exception{return Result.success(schedules.saveTerm(id,config));}
    @PostMapping("/timetable/preview")
    public Result<?> preview(@RequestParam long termId,@RequestParam MultipartFile file,
            @RequestParam(defaultValue="UTF-8")String encoding,@RequestParam(defaultValue="{}")String columns,
            @RequestParam(defaultValue="{}")String roomAliases,HttpServletRequest request)throws Exception {
        return Result.success(schedules.preview(termId,(Long)request.getAttribute("userId"),file,encoding,json.readTree(columns),json.readTree(roomAliases)));
    }
    @PostMapping("/timetable/commit/{id}") public Result<?> commit(@PathVariable String id,HttpServletRequest request)throws Exception{return Result.success(schedules.commit(id,(Long)request.getAttribute("userId")));}
    @GetMapping("/timetable/batches") public Result<?> batches(){return Result.success(jdbc.queryForList("SELECT id,term_id,filename,state,created_at,committed_at FROM schedule_import ORDER BY created_at DESC LIMIT 100"));}
    @DeleteMapping("/timetable/batches/{id}") public Result<?> rollback(@PathVariable String id){schedules.rollback(id);return Result.success();}
}
