package com.campus.service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
@Service
public class PeopleCountMonitorService {
    @Autowired private ClassroomService classroomService;
    public void updatePeopleCount(String roomNumber, int count) {
        classroomService.updatePeopleCount(roomNumber, count);
    }
}
