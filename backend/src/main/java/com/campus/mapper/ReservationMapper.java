package com.campus.mapper;

import com.campus.entity.Classroom;
import com.campus.entity.Reservation;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ReservationMapper {
    @Select("SELECT * FROM reservation")
    List<Reservation> findAll();

    @Select("SELECT * FROM reservation WHERE id = #{id}")
    Reservation findById(Long id);

    @Select("SELECT r.*, c.room_number, c.building FROM reservation r JOIN classroom c ON c.id=r.classroom_id WHERE r.user_id = #{userId} ORDER BY r.create_time DESC")
    List<Reservation> findByUserId(Long userId);

    @Select("SELECT * FROM reservation WHERE classroom_id = #{classroomId} AND status IN ('PENDING','APPROVED','CONFIRMED')")
    List<Reservation> findByClassroomId(Long classroomId);

    @Select("SELECT r.*, u.username, c.room_number, c.building FROM reservation r " +
            "LEFT JOIN user u ON r.user_id = u.id " +
            "LEFT JOIN classroom c ON r.classroom_id = c.id")
    List<Reservation> findAllWithDetails();

    @Select("SELECT * FROM reservation WHERE classroom_id = #{classroomId} AND status IN ('PENDING','APPROVED','CONFIRMED') " +
            "AND start_time < #{endTime} AND end_time > #{startTime}")
    List<Reservation> findConflictingReservations(@Param("classroomId") Long classroomId,
                                                   @Param("startTime") String startTime,
                                                   @Param("endTime") String endTime);

    @Select("SELECT c.id, c.room_number, c.building, c.floor, c.capacity, c.campus, COUNT(r.id) as visitCount " +
            "FROM reservation r " +
            "JOIN classroom c ON r.classroom_id = c.id " +
            "WHERE r.user_id = #{userId} AND r.status IN ('PENDING','APPROVED','CONFIRMED') " +
            "GROUP BY c.id, c.room_number, c.building, c.floor, c.capacity, c.campus " +
            "ORDER BY visitCount DESC LIMIT 5")
    List<Classroom> findFrequentClassrooms(Long userId);

    @Insert("INSERT INTO reservation(user_id, classroom_id, start_time, end_time, purpose, status) " +
            "VALUES(#{userId}, #{classroomId}, #{startTime}, #{endTime}, #{purpose}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Reservation reservation);

    @Update("UPDATE reservation SET status = #{status} WHERE id = #{id}")
    int updateStatus(Reservation reservation);

    @Delete("DELETE FROM reservation WHERE id = #{id}")
    int deleteById(Long id);
}
