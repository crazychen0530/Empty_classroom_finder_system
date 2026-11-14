package com.campus.mapper;

import com.campus.entity.Timetable;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface TimetableMapper {
    @Select("SELECT * FROM timetable")
    List<Timetable> findAll();

    @Select("SELECT * FROM timetable WHERE id = #{id}")
    Timetable findById(Long id);

    @Select("SELECT * FROM timetable WHERE classroom_id = #{classroomId}")
    List<Timetable> findByClassroomId(Long classroomId);

    @Select("SELECT t.*, c.room_number as classroom_number, c.building, c.floor " +
            "FROM timetable t " +
            "LEFT JOIN classroom c ON t.classroom_id = c.id " +
            "ORDER BY c.building, c.floor, t.day_of_week, t.time_slot")
    List<Timetable> findAllWithDetails();

    @Select("SELECT t.*, c.room_number as classroom_number, c.building, c.floor " +
            "FROM timetable t " +
            "LEFT JOIN classroom c ON t.classroom_id = c.id " +
            "WHERE t.classroom_id = #{classroomId} " +
            "ORDER BY t.day_of_week, t.time_slot")
    List<Timetable> findByClassroomIdWithDetails(Long classroomId);

    @Select("SELECT t.*, c.room_number as classroom_number, c.building, c.floor " +
            "FROM timetable t " +
            "LEFT JOIN classroom c ON t.classroom_id = c.id " +
            "WHERE t.day_of_week = #{dayOfWeek} AND t.time_slot = #{timeSlot}")
    List<Timetable> findByDayAndTimeSlot(@Param("dayOfWeek") Integer dayOfWeek, @Param("timeSlot") Integer timeSlot);

    @Select("SELECT DISTINCT t.classroom_id FROM timetable t " +
            "WHERE t.day_of_week = #{dayOfWeek} AND t.time_slot = #{timeSlot}")
    List<Long> findClassroomIdsByDayAndTimeSlot(@Param("dayOfWeek") Integer dayOfWeek, @Param("timeSlot") Integer timeSlot);

    @Insert("INSERT INTO timetable(classroom_id, course_name, day_of_week, time_slot, teacher, week_range) " +
            "VALUES(#{classroomId}, #{courseName}, #{dayOfWeek}, #{timeSlot}, #{teacher}, #{weekRange})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Timetable timetable);

    @Update("UPDATE timetable SET classroom_id = #{classroomId}, course_name = #{courseName}, " +
            "day_of_week = #{dayOfWeek}, time_slot = #{timeSlot}, teacher = #{teacher}, week_range = #{weekRange} WHERE id = #{id}")
    int update(Timetable timetable);

    @Delete("DELETE FROM timetable WHERE id = #{id}")
    int deleteById(Long id);

    @Delete("DELETE FROM timetable")
    int deleteAll();
}
