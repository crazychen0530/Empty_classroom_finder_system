package com.campus.controller;

import com.campus.common.Result;
import com.campus.entity.User;
import com.campus.entity.Classroom;
import com.campus.entity.Timetable;
import com.campus.entity.Reservation;
import com.campus.mapper.UserMapper;
import com.campus.mapper.ClassroomMapper;
import com.campus.mapper.TimetableMapper;
import com.campus.mapper.ReservationMapper;
import com.campus.service.UserService;
import com.campus.service.ClassroomService;
import com.campus.service.TimetableService;
import com.campus.service.ReservationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    @Autowired
    private UserService userService;

    @Autowired
    private ClassroomService classroomService;

    @Autowired
    private TimetableService timetableService;

    @Autowired
    private ReservationService reservationService;

    private boolean isAdmin(HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        return "ADMIN".equals(role);
    }

    @GetMapping("/users")
    public Result<List<User>> getUsers(HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        List<User> users = userMapper.findAll();
        for (User user : users) {
            user.setPassword(null);
        }
        return Result.success(users);
    }

    @Autowired
    private UserMapper userMapper;

    @DeleteMapping("/users/{id}")
    public Result<Void> deleteUser(@PathVariable Long id, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        userMapper.deleteById(id);
        return Result.success();
    }

    @GetMapping("/classrooms")
    public Result<List<Classroom>> getClassrooms(HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        return Result.success(classroomService.findAll());
    }

    @PostMapping("/classrooms")
    public Result<Classroom> createClassroom(@RequestBody Classroom classroom, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        try {
            return Result.success(classroomService.save(classroom));
        } catch (Exception e) {
            return Result.error(e.getMessage());
        }
    }

    @PutMapping("/classrooms/{id}")
    public Result<Classroom> updateClassroom(@PathVariable Long id, @RequestBody Classroom classroom, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        classroom.setId(id);
        try {
            return Result.success(classroomService.save(classroom));
        } catch (Exception e) {
            return Result.error(e.getMessage());
        }
    }

    @DeleteMapping("/classrooms/{id}")
    public Result<Void> deleteClassroom(@PathVariable Long id, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        classroomService.delete(id);
        return Result.success();
    }

    @GetMapping("/courses")
    public Result<List<Timetable>> getCourses(HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        return Result.success(timetableService.findAllWithDetails());
    }

    @PostMapping("/courses")
    public Result<Timetable> createCourse(@RequestBody Timetable timetable, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        return Result.success(timetableService.save(timetable));
    }

    @PutMapping("/courses/{id}")
    public Result<Timetable> updateCourse(@PathVariable Long id, @RequestBody Timetable timetable, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        timetable.setId(id);
        return Result.success(timetableService.save(timetable));
    }

    @DeleteMapping("/courses/{id}")
    public Result<Void> deleteCourse(@PathVariable Long id, HttpServletRequest request) {
        if (!isAdmin(request)) {
            return Result.error(403, "无权限");
        }
        timetableService.delete(id);
        return Result.success();
    }

    @GetMapping("/reservations")
    public Result<List<Reservation>> getAllReservations() {
        return Result.success(reservationService.findAll());
    }

    @PutMapping("/reservations/{id}/approve")
    public Result<Void> approveReservation(@PathVariable Long id) {
        reservationService.approveReservation(id);
        return Result.success();
    }

    @PutMapping("/reservations/{id}/reject")
    public Result<Void> rejectReservation(@PathVariable Long id) {
        reservationService.rejectReservation(id);
        return Result.success();
    }

    @DeleteMapping("/reservations/{id}")
    public Result<Void> deleteReservation(@PathVariable Long id) {
        reservationService.deleteReservation(id);
        return Result.success();
    }
}
