package com.campus.controller;

import com.campus.common.Result;
import com.campus.entity.Classroom;
import com.campus.service.ClassroomService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/classrooms")
public class ClassroomController {
    @Autowired
    private ClassroomService classroomService;

    @GetMapping
    public Result<List<Classroom>> findAll() {
        return Result.success(classroomService.findAll());
    }

    @GetMapping("/{id}")
    public Result<Classroom> findById(@PathVariable Long id) {
        return Result.success(classroomService.findById(id));
    }

    @GetMapping("/empty")
    public Result<List<Classroom>> findEmptyClassrooms(
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) String building,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) Integer minCapacity,
            @RequestParam(required = false) Integer maxOccupancyRate) {
        return Result.success(classroomService.findEmptyClassrooms(campus, building, floor, minCapacity, maxOccupancyRate));
    }

    @GetMapping("/search")
    public Result<List<Classroom>> search(
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) String building,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) Integer minCapacity) {
        return Result.success(classroomService.findByConditions(campus, building, floor, minCapacity));
    }
}
