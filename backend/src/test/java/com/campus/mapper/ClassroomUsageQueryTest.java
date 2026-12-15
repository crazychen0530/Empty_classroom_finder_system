package com.campus.mapper;

import com.campus.entity.Classroom;
import com.campus.entity.RealTimeUsage;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClassroomUsageQueryTest {
    @Test
    void legacyUsageRowsDoNotDuplicateRoomsAndLatestObservationWins() throws Exception {
        var dataSource = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        // Keep the in-memory database alive until both mapper queries finish.
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE classroom (
                        id BIGINT PRIMARY KEY, campus VARCHAR(20), building VARCHAR(20),
                        floor INT, capacity INT
                    )
                    """);
            statement.execute("""
                    CREATE TABLE real_time_usage (
                        id BIGINT PRIMARY KEY, classroom_id BIGINT,
                        current_count INT, update_time DATETIME
                    )
                    """);
            statement.execute("INSERT INTO classroom VALUES (1,'Main','A',1,20),(2,'Main','A',1,30),(3,'Main','B',1,40)");
            statement.execute("""
                    INSERT INTO real_time_usage VALUES
                    (10,1,0,'2026-01-01 12:00:00'),
                    (11,1,7,'2026-01-01 11:59:00'),
                    (12,1,6,NULL),
                    (20,2,9,'2026-01-01 12:00:00'),
                    (21,2,NULL,'2026-01-01 12:00:00'),
                    (30,3,4,'2026-01-01 12:00:00')
                    """);

            var configuration = new Configuration(new Environment("legacy", new JdbcTransactionFactory(), dataSource));
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.addMapper(ClassroomMapper.class);
            configuration.addMapper(RealTimeUsageMapper.class);

            try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession()) {
                var classrooms = session.getMapper(ClassroomMapper.class);
                var usage = session.getMapper(RealTimeUsageMapper.class);
                var ids = classrooms.findByConditions("Main", "A", 1, 20)
                        .stream().map(Classroom::getId).sorted().toList();
                assertEquals(List.of(1L, 2L), ids);

                var observations = usage.findLatestByClassroomIds(ids).stream()
                        .sorted(java.util.Comparator.comparing(RealTimeUsage::getClassroomId)).toList();
                assertEquals(List.of(10L, 21L), observations.stream().map(RealTimeUsage::getId).toList());
                assertEquals(0, observations.get(0).getCurrentCount());
                assertEquals(LocalDateTime.of(2026, 1, 1, 12, 0), observations.get(0).getUpdateTime());
                assertNull(observations.get(1).getCurrentCount());
                assertEquals(usage.findByClassroomId(1L), observations.get(0));
                assertEquals(usage.findByClassroomId(2L), observations.get(1));
            }
        }
    }
}
