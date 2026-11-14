package com.campus.controller;

import com.campus.common.Result;
import com.campus.entity.Timetable;
import com.campus.service.TimetableService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/timetable")
public class TimetableController {
    @Autowired
    private TimetableService timetableService;

    @GetMapping
    public Result<List<Timetable>> findAll() {
        return Result.success(timetableService.findAllWithDetails());
    }

    @GetMapping("/{id}")
    public Result<Timetable> findById(@PathVariable Long id) {
        return Result.success(timetableService.findById(id));
    }

    @GetMapping("/classroom/{classroomId}")
    public Result<List<Timetable>> findByClassroomId(@PathVariable Long classroomId) {
        return Result.success(timetableService.findByClassroomId(classroomId));
    }

    @PostMapping
    public Result<Timetable> create(@RequestBody Timetable timetable) {
        return Result.success(timetableService.save(timetable));
    }

    @PostMapping("/import")
    public Result<String> importFromCsv(HttpServletRequest request) {
        // Check admin permission
        Object roleObj = request.getAttribute("role");
        if (roleObj == null || !"ADMIN".equals(roleObj.toString())) {
            return Result.error(403, "只有管理员可以导入课程表");
        }
        
        // TODO: Parse CSV file - temporarily not implemented
        return Result.error(410, "请使用 /api/admin/integration/timetable/preview 上传并预览课表");
    }

    @PostMapping("/generate-mock")
    public Result<String> generateMockData() {
        if (true) return Result.error(410, "演示课表生成功能已停用，请使用管理员课表导入");
        return Result.success("模拟课程数据生成成功");
    }

    @PostMapping("/clear")
    public Result<String> clearAll(HttpServletRequest request) {
        Object roleObj = request.getAttribute("role");
        if (roleObj == null || !"ADMIN".equals(roleObj.toString())) {
            return Result.error(403, "只有管理员可以清空课程表");
        }
        
        timetableService.deleteAll();
        return Result.success("课程表已清空");
    }

    @PutMapping("/{id}")
    public Result<Timetable> update(@PathVariable Long id, @RequestBody Timetable timetable) {
        timetable.setId(id);
        return Result.success(timetableService.save(timetable));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        timetableService.delete(id);
        return Result.success();
    }
}
