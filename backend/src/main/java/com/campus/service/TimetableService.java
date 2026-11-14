package com.campus.service;

import com.campus.entity.Timetable;
import com.campus.mapper.ClassroomMapper;
import com.campus.mapper.TimetableMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Service
public class TimetableService {
    @Autowired
    private TimetableMapper timetableMapper;

    @Autowired
    private ClassroomMapper classroomMapper;

    private static final String[] COURSE_NAMES = {
        "数据结构与算法", "计算机网络", "操作系统", "数据库原理", "软件工程",
        "人工智能", "机器学习", "深度学习", "云计算", "大数据技术",
        "Web开发技术", "移动应用开发", "离散数学", "编译原理", "计算机组成原理",
        "算法设计与分析", "信息安全", "图像处理", "虚拟现实技术", "区块链技术"
    };

    private static final String[] TEACHERS = {
        "张教授", "李教授", "王教授", "刘教授", "陈教授",
        "杨教授", "赵教授", "黄教授", "周教授", "吴教授"
    };

    private static final String WEEK_RANGE = "1-16";

    public List<Timetable> findAll() {
        return timetableMapper.findAllWithDetails();
    }

    public Timetable findById(Long id) {
        return timetableMapper.findById(id);
    }

    public List<Timetable> findByClassroomId(Long classroomId) {
        return timetableMapper.findByClassroomIdWithDetails(classroomId);
    }

    public List<Timetable> findAllWithDetails() {
        return timetableMapper.findAllWithDetails();
    }

    public List<Timetable> findByDayAndTimeSlot(Integer dayOfWeek, Integer timeSlot) {
        return timetableMapper.findByDayAndTimeSlot(dayOfWeek, timeSlot);
    }

    public List<Long> findOccupiedClassroomIds(Integer dayOfWeek, Integer timeSlot) {
        return timetableMapper.findClassroomIdsByDayAndTimeSlot(dayOfWeek, timeSlot);
    }

    public Timetable save(Timetable timetable) {
        if (timetable.getId() == null) {
            timetableMapper.insert(timetable);
        } else {
            timetableMapper.update(timetable);
        }
        return timetable;
    }

    public void delete(Long id) {
        timetableMapper.deleteById(id);
    }

    public void deleteAll() {
        timetableMapper.deleteAll();
    }

    public void batchSave(List<Timetable> timetables) {
        for (Timetable timetable : timetables) {
            timetableMapper.insert(timetable);
        }
    }

    public void generateMockData() {
        timetableMapper.deleteAll();

        List<com.campus.entity.Classroom> classrooms = classroomMapper.findAll();
        Random random = new Random();

        for (com.campus.entity.Classroom classroom : classrooms) {
            int coursesCount = random.nextInt(8) + 2;

            List<Timetable> usedSlots = new ArrayList<>();

            for (int i = 0; i < coursesCount; i++) {
                Timetable timetable = new Timetable();
                timetable.setClassroomId(classroom.getId());
                timetable.setCourseName(COURSE_NAMES[random.nextInt(COURSE_NAMES.length)]);
                timetable.setTeacher(TEACHERS[random.nextInt(TEACHERS.length)]);
                timetable.setWeekRange(WEEK_RANGE);

                int dayOfWeek = random.nextInt(5) + 1;
                int timeSlot = random.nextInt(5) + 1;

                boolean slotUsed = false;
                for (Timetable existing : usedSlots) {
                    if (existing.getDayOfWeek() == dayOfWeek && existing.getTimeSlot() == timeSlot) {
                        slotUsed = true;
                        break;
                    }
                }

                if (!slotUsed) {
                    timetable.setDayOfWeek(dayOfWeek);
                    timetable.setTimeSlot(timeSlot);
                    usedSlots.add(timetable);
                    timetableMapper.insert(timetable);
                }
            }
        }
    }
}
