package com.campus.integration;
import com.campus.common.Result;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
public class CameraController {
    @Autowired private CameraService cameras;
    @GetMapping("/api/admin/cameras") public Result<?> list(){return Result.success(cameras.list());}
    @PostMapping("/api/admin/cameras") public Result<?> register(@RequestBody JsonNode body){return Result.success(cameras.register(body));}
    @PutMapping("/api/admin/cameras/{id}") public Result<?> update(@PathVariable long id,@RequestBody JsonNode body){cameras.update(id,body);return Result.success();}
    @PostMapping("/api/admin/cameras/{id}/rotate-token") public Result<?> rotate(@PathVariable long id){return Result.success(cameras.rotate(id));}
    @PostMapping("/api/admin/cameras/template") public Result<?> template(@RequestBody JsonNode body){return Result.success(Map.of("source",CameraConnection.template(body)));}
    @GetMapping("/api/cameras/{id}/config") public Result<?> config(@PathVariable long id,@RequestHeader("X-Camera-Token")String token,javax.servlet.http.HttpServletResponse response){response.setHeader("Cache-Control","no-store");return Result.success(cameras.config(id,token));}
    @PostMapping("/api/cameras/{id}/heartbeat") public Result<?> heartbeat(@PathVariable long id,@RequestHeader("X-Camera-Token")String token,@RequestBody JsonNode body){return Result.success(cameras.heartbeat(id,token,body));}
    @PostMapping("/api/cameras/{id}/observations") public Result<?> report(@PathVariable long id,@RequestHeader("X-Camera-Token")String token,@RequestBody JsonNode body){return Result.success(cameras.report(id,token,body));}
}
