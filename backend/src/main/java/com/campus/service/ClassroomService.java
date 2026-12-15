package com.campus.service;

import com.campus.entity.Classroom;
import com.campus.entity.RealTimeUsage;
import com.campus.mapper.ClassroomMapper;
import com.campus.mapper.RealTimeUsageMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.campus.mapper.CameraMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class ClassroomService {
    @Autowired
    private ClassroomMapper classroomMapper;

    @Autowired
    private RealTimeUsageMapper realTimeUsageMapper;

    @Autowired
    private TimetableService timetableService;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    private static final long COUNT_FRESHNESS_SECONDS = 120;
    private static final String PEOPLE_COUNT_KEY = "classrooms:count:v2:";
    @Autowired private CameraMapper cameraMapper;
    @Autowired private JdbcTemplate jdbc;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ClassroomService.class);

    public void attachCounts(List<Classroom> rooms) {
        if (rooms.isEmpty()) return;

        List<Long> classroomIds = rooms.stream().map(Classroom::getId).distinct().toList();
        Map<Long, RealTimeUsage> usage = realTimeUsageMapper.findLatestByClassroomIds(classroomIds).stream()
                .collect(Collectors.toMap(RealTimeUsage::getClassroomId, u -> u));
        Set<Long> covered = new HashSet<>(jdbc.queryForList("SELECT DISTINCT r.classroom_id FROM schedule_rule r JOIN academic_term t ON t.id=r.term_id WHERE CURDATE()>=t.start_date AND CURDATE()<DATE_ADD(t.start_date,INTERVAL (t.weeks*7) DAY)", Long.class));
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(COUNT_FRESHNESS_SECONDS);
        for (Classroom room : rooms) {
            room.setScheduleKnown(covered.contains(room.getId()));
            RealTimeUsage u = usage.get(room.getId());
            room.setCountUpdatedAt(u == null ? null : u.getUpdateTime());
            room.setCurrentCount(isFresh(u, cutoff) ? u.getCurrentCount() : null);
        }
    }

    private boolean isFresh(RealTimeUsage usage, LocalDateTime cutoff) {
        return usage != null && usage.getUpdateTime() != null && usage.getUpdateTime().isAfter(cutoff);
    }

    public List<Classroom> findAll() {
        List<Classroom> rooms = classroomMapper.findAll();
        attachCounts(rooms);
        return rooms;
    }

    public Classroom findById(Long id) {
        Classroom room = classroomMapper.findById(id);
        if (room != null) attachCounts(java.util.Collections.singletonList(room));
        return room;
    }

    public List<Classroom> findByConditions(String campus, String building, Integer floor, Integer minCapacity) {
        List<Classroom> rooms = classroomMapper.findByConditions(campus, building, floor, minCapacity);
        attachCounts(rooms);
        return rooms;
    }

    public List<Classroom> findEmptyClassrooms(String campus, String building, Integer floor, Integer minCapacity, Integer maxOccupancyRate) {
        List<Classroom> classrooms = classroomMapper.findByConditions(campus, building, floor, minCapacity);

        if (classrooms.isEmpty()) {
            return classrooms;
        }

        Set<Long> occupiedIds = new HashSet<>(jdbc.queryForList("SELECT DISTINCT classroom_id FROM schedule_event WHERE start_time <= NOW() AND end_time > NOW()", Long.class));
        classrooms.removeIf(c -> occupiedIds.contains(c.getId()));
        Set<Long> reserved = new HashSet<>(jdbc.queryForList("SELECT DISTINCT classroom_id FROM reservation WHERE status IN ('PENDING','APPROVED','CONFIRMED') AND start_time <= NOW() AND end_time > NOW()", Long.class));
        classrooms.removeIf(c -> reserved.contains(c.getId()));
        attachCounts(classrooms);
        if (maxOccupancyRate != null) {
            if (maxOccupancyRate < 0 || maxOccupancyRate > 100) throw new IllegalArgumentException("占用率应在 0 到 100 之间");
            classrooms.removeIf(c -> c.getCurrentCount() == null || c.getCapacity() <= 0 ||
                    c.getCurrentCount() * 100.0 / c.getCapacity() > maxOccupancyRate);
        }

        return classrooms;
    }

    private int getCurrentTimeSlot() {
        LocalTime now = LocalTime.now();
        String[][] slots = {{"08:00","10:00"},{"10:10","12:10"},{"14:00","16:00"},{"16:10","18:10"},{"19:00","21:00"}};
        for (int i = 0; i < slots.length; i++)
            if (!now.isBefore(LocalTime.parse(slots[i][0])) && now.isBefore(LocalTime.parse(slots[i][1]))) return i + 1;
        return 0;
    }

    public Classroom save(Classroom classroom) {
        if(classroom.getRoomNumber()==null||!classroom.getRoomNumber().matches("[A-Za-z0-9_-]{1,20}")||classroom.getCapacity()==null||classroom.getCapacity()<1||classroom.getFloor()==null)
            throw new IllegalArgumentException("教室号限1-20位字母数字、下划线或短横线，容量须大于0，楼层必填");
        Classroom existing = classroomMapper.findByRoomNumber(classroom.getRoomNumber());
        if (existing != null && (classroom.getId() == null || !classroom.getId().equals(existing.getId()))) {
            throw new RuntimeException("教室号已存在");
        }

        if (classroom.getId() == null) {
            classroomMapper.insert(classroom);
        } else {
            classroomMapper.update(classroom);
        }
        return classroom;
    }

    public void delete(Long id) {
        classroomMapper.deleteById(id);
    }

    public Integer getPeopleCount(String roomNumber) {
        Classroom room = classroomMapper.findByRoomNumber(roomNumber);
        if (room == null) throw new IllegalArgumentException("教室不存在");
        try {
            String cached = redisTemplate.opsForValue().get(PEOPLE_COUNT_KEY + roomNumber);
            if (cached != null) return Integer.valueOf(cached);
        } catch (RuntimeException e) { log.warn("Redis unavailable; using database counts"); }
        RealTimeUsage usage = realTimeUsageMapper.findByClassroomId(room.getId());
        return isFresh(usage, LocalDateTime.now().minusSeconds(COUNT_FRESHNESS_SECONDS)) ? usage.getCurrentCount() : null;
    }

    @Transactional
    public void invalidatePeopleCount(String roomNumber) {
        Classroom room=classroomMapper.findByRoomNumber(roomNumber);
        if(room==null)return;
        classroomMapper.lockById(room.getId());
        jdbc.update("UPDATE real_time_usage SET update_time='1970-01-02 00:00:00' WHERE classroom_id=?",room.getId());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){
                try{redisTemplate.delete(PEOPLE_COUNT_KEY+roomNumber);}catch(RuntimeException e){log.warn("Redis cache invalidation failed");}
            }
        });
    }

    @Transactional
    public void updatePeopleCount(String roomNumber, Integer count) {
        if (count == null || count < 0 || count > 10000) throw new IllegalArgumentException("人数必须为 0 到 10000 的整数");
        Classroom room = classroomMapper.findByRoomNumber(roomNumber);
        if (room == null) throw new IllegalArgumentException("教室不存在");
        RealTimeUsage usage = new RealTimeUsage();
        usage.setClassroomId(room.getId());
        usage.setCurrentCount(count);
        // Existing deployments may not have a unique key on classroom_id.
        // Serialize writers on the parent row and update existing records safely.
        classroomMapper.lockById(room.getId());
        if (realTimeUsageMapper.findByClassroomId(room.getId()) == null) realTimeUsageMapper.insert(usage);
        else realTimeUsageMapper.updateCount(usage);
        cameraMapper.updateCount(room.getId(), count);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { redisTemplate.opsForValue().set(PEOPLE_COUNT_KEY + roomNumber, count.toString(), COUNT_FRESHNESS_SECONDS, TimeUnit.SECONDS); }
                catch (RuntimeException e) { log.warn("Count saved in MySQL; Redis cache write failed"); }
            }
        });
    }
}
