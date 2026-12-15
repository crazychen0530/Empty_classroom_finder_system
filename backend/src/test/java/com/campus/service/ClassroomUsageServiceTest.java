package com.campus.service;

import com.campus.entity.Classroom;
import com.campus.entity.RealTimeUsage;
import com.campus.mapper.ClassroomMapper;
import com.campus.mapper.RealTimeUsageMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ClassroomUsageServiceTest {
    private final ClassroomMapper rooms = mock(ClassroomMapper.class);
    private final RealTimeUsageMapper usage = mock(RealTimeUsageMapper.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ClassroomService service = new ClassroomService();

    ClassroomUsageServiceTest() {
        ReflectionTestUtils.setField(service, "classroomMapper", rooms);
        ReflectionTestUtils.setField(service, "realTimeUsageMapper", usage);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    @Test
    void emptySearchFiltersBookingsAndClassesBeforeLoadingOnlyRemainingCounts() {
        var zero = room(1L);
        var stale = room(2L);
        var unknown = room(3L);
        var course = room(4L);
        var reserved = room(5L);
        var now = LocalDateTime.now();
        when(rooms.findByConditions(null, "A", null, null))
                .thenAnswer(invocation -> new ArrayList<>(List.of(zero, stale, unknown, course, reserved)));
        when(jdbc.queryForList(contains("FROM schedule_event"), eq(Long.class))).thenReturn(List.of(4L));
        when(jdbc.queryForList(contains("FROM reservation"), eq(Long.class))).thenReturn(List.of(5L));
        when(jdbc.queryForList(contains("FROM schedule_rule"), eq(Long.class))).thenReturn(List.of(1L, 3L));
        when(usage.findLatestByClassroomIds(List.of(1L, 2L, 3L))).thenReturn(List.of(
                usage(1L, 0, now.minusSeconds(5)), usage(2L, 9, now.minusMinutes(5))));

        assertEquals(List.of(zero, stale, unknown), service.findEmptyClassrooms(null, "A", null, null, null));
        assertEquals(0, zero.getCurrentCount());
        assertNull(stale.getCurrentCount());
        assertEquals(now.minusMinutes(5), stale.getCountUpdatedAt());
        assertNull(unknown.getCurrentCount());
        assertNull(unknown.getCountUpdatedAt());
        assertTrue(unknown.isScheduleKnown());
        assertEquals(List.of(zero), service.findEmptyClassrooms(null, "A", null, null, 0));
        verify(usage, times(2)).findLatestByClassroomIds(List.of(1L, 2L, 3L));
    }

    @Test
    void detailKeepsScheduleCoverageWithoutAUsageRow() {
        var room = room(3L);
        when(rooms.findById(3L)).thenReturn(room);
        when(jdbc.queryForList(contains("FROM schedule_rule"), eq(Long.class))).thenReturn(List.of(3L));

        assertTrue(service.findById(3L).isScheduleKnown());
        assertNull(room.getCurrentCount());
        verify(usage).findLatestByClassroomIds(List.of(3L));
    }

    @Test
    void noRemainingRoomsSkipsCountLookupButStillValidatesOccupancy() {
        when(rooms.findByConditions(null, "A", null, null)).thenReturn(new ArrayList<>(List.of(room(4L))));
        when(jdbc.queryForList(contains("FROM schedule_event"), eq(Long.class))).thenReturn(List.of(4L));

        assertThrows(IllegalArgumentException.class, () -> service.findEmptyClassrooms(null, "A", null, null, -1));
        verifyNoInteractions(usage);
        verify(jdbc, never()).queryForList(contains("FROM schedule_rule"), eq(Long.class));
    }

    private static Classroom room(long id) {
        var room = new Classroom();
        room.setId(id);
        room.setCapacity(20);
        return room;
    }

    private static RealTimeUsage usage(long classroomId, int count, LocalDateTime updated) {
        var usage = new RealTimeUsage();
        usage.setClassroomId(classroomId);
        usage.setCurrentCount(count);
        usage.setUpdateTime(updated);
        return usage;
    }
}
