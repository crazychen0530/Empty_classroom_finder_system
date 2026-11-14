package com.campus.service;

import com.campus.dto.ReservationRequest;
import com.campus.entity.Classroom;
import com.campus.entity.Reservation;
import com.campus.mapper.ReservationMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import org.springframework.transaction.annotation.Transactional;
import com.campus.mapper.ClassroomMapper;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ReservationService {
    @Autowired
    private ReservationMapper reservationMapper;

    @Autowired
    private ClassroomService classroomService;
    @Autowired private ClassroomMapper classroomMapper;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public List<Reservation> findAll() {
        return reservationMapper.findAllWithDetails();
    }

    public Reservation findById(Long id) {
        return reservationMapper.findById(id);
    }

    public List<Reservation> findByUserId(Long userId) {
        return reservationMapper.findByUserId(userId);
    }

    public List<Classroom> findFrequentClassrooms(Long userId) {
        List<Classroom> classrooms = reservationMapper.findFrequentClassrooms(userId);
        classroomService.attachCounts(classrooms);
        return classrooms;
    }

    @Transactional
    public Reservation createReservation(Long userId, ReservationRequest request) {
        LocalDateTime startDateTime = LocalDateTime.parse(request.getStartTime(), FORMATTER);
        LocalDateTime endDateTime = LocalDateTime.parse(request.getEndTime(), FORMATTER);

        if (!startDateTime.isAfter(LocalDateTime.now()) || !endDateTime.isAfter(startDateTime))
            throw new IllegalArgumentException("预约开始时间须晚于当前时间，结束时间须晚于开始时间");
        if (request.getClassroomId() == null || classroomMapper.lockById(request.getClassroomId()) == null)
            throw new IllegalArgumentException("教室不存在");
        if (request.getPurpose() == null || request.getPurpose().isBlank() || request.getPurpose().length() > 200)
            throw new IllegalArgumentException("请填写 1 到 200 字的预约用途");
        int courseConflicts=jdbc.queryForObject("SELECT COUNT(*) FROM schedule_event WHERE classroom_id=? AND start_time<? AND end_time>?",Integer.class,request.getClassroomId(),endDateTime,startDateTime);
        if(courseConflicts>0) throw new IllegalArgumentException("该时段教室有课程安排");
        List<Reservation> conflicts = reservationMapper.findConflictingReservations(
                request.getClassroomId(), request.getStartTime(), request.getEndTime());

        if (conflicts != null && !conflicts.isEmpty()) {
            throw new RuntimeException("该时间段该教室已被预约");
        }

        Reservation reservation = new Reservation();
        reservation.setUserId(userId);
        reservation.setClassroomId(request.getClassroomId());
        reservation.setStartTime(startDateTime);
        reservation.setEndTime(endDateTime);
        reservation.setPurpose(request.getPurpose());
        reservation.setStatus("PENDING");

        reservationMapper.insert(reservation);
        return reservation;
    }

    public void cancelReservation(Long reservationId, Long userId) {
        Reservation reservation = reservationMapper.findById(reservationId);
        if (reservation == null) {
            throw new RuntimeException("预约不存在");
        }

        if (!reservation.getUserId().equals(userId)) {
            throw new RuntimeException("无权取消此预约");
        }

        reservation.setStatus("CANCELLED");
        reservationMapper.updateStatus(reservation);
    }

    public void deleteReservation(Long id) {
        reservationMapper.deleteById(id);
    }

    public void approveReservation(Long id) {
        Reservation reservation = reservationMapper.findById(id);
        if (reservation == null) {
            throw new RuntimeException("预约不存在");
        }
        if (!"PENDING".equals(reservation.getStatus())) throw new IllegalArgumentException("只能审批待确认预约");
        reservation.setStatus("APPROVED");
        reservationMapper.updateStatus(reservation);
    }

    public void rejectReservation(Long id) {
        Reservation reservation = reservationMapper.findById(id);
        if (reservation == null) {
            throw new RuntimeException("预约不存在");
        }
        if (!"PENDING".equals(reservation.getStatus())) throw new IllegalArgumentException("只能拒绝待确认预约");
        reservation.setStatus("REJECTED");
        reservationMapper.updateStatus(reservation);
    }
}
