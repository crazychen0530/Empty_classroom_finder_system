package com.campus.mapper;

import com.campus.entity.Camera;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface CameraMapper {
    @Select("SELECT * FROM camera WHERE classroom_id = #{classroomId}")
    Camera findByClassroomId(@Param("classroomId") Long classroomId);

    @Select("SELECT * FROM camera")
    List<Camera> findAll();

    @Update("UPDATE camera SET last_count = #{count}, last_update_time = NOW() WHERE classroom_id = #{classroomId}")
    void updateCount(@Param("classroomId") Long classroomId, @Param("count") Integer count);

    @Select("SELECT * FROM camera WHERE last_count > 0")
    List<Camera> findActiveCameras();


}

