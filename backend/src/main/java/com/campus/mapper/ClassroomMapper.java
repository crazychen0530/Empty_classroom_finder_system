package com.campus.mapper;

import com.campus.entity.Classroom;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ClassroomMapper {
    @Select("SELECT * FROM classroom WHERE id = #{id} FOR UPDATE")
    Classroom lockById(Long id);
    @Select("SELECT * FROM classroom")
    List<Classroom> findAll();

    @Select("SELECT * FROM classroom WHERE id = #{id}")
    Classroom findById(Long id);

    @Select("SELECT * FROM classroom WHERE room_number = #{roomNumber}")
    Classroom findByRoomNumber(String roomNumber);

    @Select("<script>" +
            "SELECT c.*, COALESCE(r.current_count, 0) as current_count " +
            "FROM classroom c " +
            "LEFT JOIN real_time_usage r ON c.id = r.classroom_id " +
            "WHERE 1=1 " +
            "<if test='campus != null and campus != \"\"'> AND c.campus = #{campus} </if>" +
            "<if test='building != null and building != \"\"'> AND c.building = #{building} </if>" +
            "<if test='floor != null'> AND c.floor = #{floor} </if>" +
            "<if test='minCapacity != null'> AND c.capacity >= #{minCapacity} </if>" +
            "</script>")
    List<Classroom> findByConditions(@Param("campus") String campus,
                                      @Param("building") String building,
                                      @Param("floor") Integer floor,
                                      @Param("minCapacity") Integer minCapacity);

    @Select("<script>" +
            "SELECT c.*, COALESCE(r.current_count, 0) as current_count " +
            "FROM classroom c " +
            "LEFT JOIN real_time_usage r ON c.id = r.classroom_id " +
            "WHERE NOT EXISTS (SELECT 1 FROM timetable t WHERE t.classroom_id = c.id " +
            "  AND t.day_of_week = #{dayOfWeek} " +
            "  AND t.start_time &lt;= #{currentTime} " +
            "  AND t.end_time > #{currentTime}) " +
            "AND NOT EXISTS (SELECT 1 FROM reservation res WHERE res.classroom_id = c.id " +
            "  AND res.status = 'CONFIRMED' " +
            "  AND res.start_time &lt;= #{endTime} " +
            "  AND res.end_time > #{startTime}) " +
            "<if test='campus != null and campus != \"\"'> AND c.campus = #{campus} </if>" +
            "<if test='building != null and building != \"\"'> AND c.building = #{building} </if>" +
            "<if test='floor != null'> AND c.floor = #{floor} </if>" +
            "<if test='minCapacity != null'> AND c.capacity >= #{minCapacity} </if>" +
            "</script>")
    List<Classroom> findEmptyClassrooms(@Param("dayOfWeek") Integer dayOfWeek,
                                          @Param("currentTime") String currentTime,
                                          @Param("startTime") String startTime,
                                          @Param("endTime") String endTime,
                                          @Param("campus") String campus,
                                          @Param("building") String building,
                                          @Param("floor") Integer floor,
                                          @Param("minCapacity") Integer minCapacity);

    @Insert("INSERT INTO classroom(room_number, building, floor, capacity, campus) VALUES(#{roomNumber}, #{building}, #{floor}, #{capacity}, #{campus})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Classroom classroom);

    @Update("UPDATE classroom SET room_number = #{roomNumber}, building = #{building}, floor = #{floor}, capacity = #{capacity}, campus = #{campus} WHERE id = #{id}")
    int update(Classroom classroom);

    @Delete("DELETE FROM classroom WHERE id = #{id}")
    int deleteById(Long id);
}
