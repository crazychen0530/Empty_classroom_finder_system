package com.campus.controller;
import com.campus.common.Result;
import com.campus.service.PeopleCountMonitorService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import java.util.Map;
@RestController
@RequestMapping("/api/facedetection")
public class FaceDetectionController {
    @Autowired private PeopleCountMonitorService monitor;
    @PostMapping("/update")
    public Result<?> update(@RequestBody JsonNode body, HttpServletRequest request) {
        return Result.error(410, "请使用带设备令牌的 /api/cameras/{id}/observations 接口");
    }
}
