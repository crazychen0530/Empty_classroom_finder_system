package com.campus.mapper;

import com.campus.entity.RealTimeUsage;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface RealTimeUsageMapper {
    @Insert("INSERT INTO real_time_usage(classroom_id,current_count,update_time) VALUES(#{classroomId},#{currentCount},NOW()) ON DUPLICATE KEY UPDATE current_count=VALUES(current_count),update_time=NOW()")
    int upsert(RealTimeUsage usage);
    @Select("SELECT * FROM real_time_usage WHERE classroom_id = #{classroomId} ORDER BY update_time DESC, id DESC LIMIT 1")
    RealTimeUsage findByClassroomId(Long classroomId);

    // Legacy databases may have more than one observation per classroom.
    @Select("""
            <script>
            SELECT id, classroom_id, current_count, update_time
            FROM (
                SELECT id, classroom_id, current_count, update_time,
                       ROW_NUMBER() OVER (PARTITION BY classroom_id ORDER BY update_time DESC, id DESC) AS usage_rank
                FROM real_time_usage
                WHERE classroom_id IN
                <foreach collection="classroomIds" item="id" open="(" separator="," close=")">
                    #{id}
                </foreach>
            ) ranked
            WHERE usage_rank = 1
            </script>
            """)
    List<RealTimeUsage> findLatestByClassroomIds(@Param("classroomIds") List<Long> classroomIds);

    @Insert("INSERT INTO real_time_usage(classroom_id, current_count) VALUES(#{classroomId}, #{currentCount})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RealTimeUsage usage);

    @Update("UPDATE real_time_usage SET current_count = #{currentCount}, update_time = NOW() WHERE classroom_id = #{classroomId}")
    int updateCount(RealTimeUsage usage);
}
