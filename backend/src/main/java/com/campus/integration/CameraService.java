package com.campus.integration;

import com.campus.service.ClassroomService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class CameraService implements ApplicationRunner {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ClassroomService classrooms;
    @Autowired private CameraSecrets secrets;
    private final ObjectMapper json=new ObjectMapper();
    @Override @Transactional public void run(ApplicationArguments args){
        // Preserve tokens while migrating legacy plaintext connections.
        for(var d:jdbc.queryForList("SELECT d.id,d.source_url FROM detector_device d LEFT JOIN detector_connection x ON x.device_id=d.id WHERE x.device_id IS NULL")){
            long id=((Number)d.get("id")).longValue();
            ObjectNode c=CameraConnection.normalize(json.createObjectNode().put("source",(String)d.get("source_url")),json.createObjectNode());
            insertConnection(id,c);
            jdbc.update("UPDATE detector_device SET source_url=? WHERE id=?",CameraConnection.display(c),id);
        }
        for(Long id:jdbc.queryForList("SELECT device_id FROM detector_connection",Long.class))read(id);
    }
    private ObjectNode read(long id){
        String encrypted=jdbc.queryForObject("SELECT encrypted_config FROM detector_connection WHERE device_id=?",String.class,id);
        try{return (ObjectNode)json.readTree(secrets.decrypt(encrypted,id));}catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("设备配置损坏");}
    }
    private void insertConnection(long id,ObjectNode c){jdbc.update("INSERT INTO detector_connection(device_id,encrypted_config) VALUES(?,?)",id,secrets.encrypt(c.toString(),id));}
    public List<Map<String,Object>> list(){
        var rows=jdbc.queryForList("SELECT d.id,d.name,d.classroom_id,c.room_number,d.source_url,d.enabled,d.last_seen,d.last_count,x.config_version,x.heartbeat_at,x.error_code,x.frame_width,x.frame_height,CASE WHEN d.enabled=0 THEN 'DISABLED' WHEN x.heartbeat_at IS NULL AND d.last_seen IS NULL THEN 'NEVER_SEEN' WHEN x.heartbeat_at>=DATE_SUB(NOW(),INTERVAL 30 SECOND) THEN x.stream_state WHEN d.last_seen>=DATE_SUB(NOW(),INTERVAL 120 SECOND) AND x.heartbeat_at IS NULL THEN 'STREAMING' ELSE 'OFFLINE' END AS status FROM detector_device d JOIN classroom c ON c.id=d.classroom_id JOIN detector_connection x ON x.device_id=d.id ORDER BY d.id");
        for(var d:rows){ObjectNode c=read(((Number)d.get("id")).longValue());c.remove(List.of("source","password"));c.put("hasCredentials",!c.path("username").asText().isEmpty());d.put("connection",c);}
        return rows;
    }
    private String token(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    @Transactional public Map<String,Object> register(JsonNode body){
        String room=body.path("roomNumber").asText(),name=body.path("name").asText().trim();
        if(name.isBlank()||name.length()>100)throw new IllegalArgumentException("设备名称必填且不超过 100 字");
        ObjectNode c=CameraConnection.normalize(body,json.createObjectNode());
        var rows=jdbc.queryForList("SELECT id FROM classroom WHERE room_number=? FOR UPDATE",room);
        if(rows.isEmpty())throw new IllegalArgumentException("教室不存在");long classroomId=((Number)rows.get(0).get("id")).longValue();
        if(jdbc.queryForObject("SELECT COUNT(*) FROM detector_device WHERE classroom_id=?",Integer.class,classroomId)>0)throw new IllegalArgumentException("该教室已绑定摄像头，请更新现有设备");
        String token=token();
        jdbc.update("INSERT INTO detector_device(classroom_id,name,source_url,token_hash) VALUES(?,?,?,?)",classroomId,name,CameraConnection.display(c),ScheduleImportService.hash(token));
        long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);insertConnection(id,c);
        return Map.of("cameraId",id,"token",token,"roomNumber",room);
    }
    @Transactional public void update(long id,JsonNode body){
        var rows=jdbc.queryForList("SELECT d.*,c.room_number FROM detector_device d JOIN classroom c ON c.id=d.classroom_id WHERE d.id=? FOR UPDATE",id);
        if(rows.isEmpty())throw new IllegalArgumentException("设备不存在");var d=rows.get(0);
        ObjectNode c=CameraConnection.normalize(body,read(id));
        String name=body.path("name").asText((String)d.get("name")).trim();
        if(name.isEmpty()||name.length()>100||body.has("enabled")&&!body.get("enabled").isBoolean())throw new IllegalArgumentException("设备名称或 enabled 格式无效");
        boolean enabled=body.has("enabled")?body.get("enabled").asBoolean():enabled(d);
        jdbc.update("UPDATE detector_device SET name=?,source_url=?,enabled=?,last_seen=NULL,last_count=NULL WHERE id=?",name,CameraConnection.display(c),enabled,id);
        jdbc.update("UPDATE detector_connection SET encrypted_config=?,config_version=config_version+1,heartbeat_at=NULL,stream_state='CONNECTING',error_code='',last_captured=NULL WHERE device_id=?",secrets.encrypt(c.toString(),id),id);
        classrooms.invalidatePeopleCount((String)d.get("room_number"));
    }
    @Transactional public Map<String,Object> rotate(long id){
        String token=token();
        if(jdbc.update("UPDATE detector_device SET token_hash=? WHERE id=?",ScheduleImportService.hash(token),id)==0)throw new IllegalArgumentException("设备不存在");
        return Map.of("cameraId",id,"token",token);
    }
    private boolean enabled(Map<String,Object> d){return Boolean.TRUE.equals(d.get("enabled"))||Integer.valueOf(1).equals(d.get("enabled"));}
    public Map<String,Object> authorize(long id,String token){
        var rows=jdbc.queryForList("SELECT d.*,c.room_number,x.config_version,x.last_captured FROM detector_device d JOIN classroom c ON c.id=d.classroom_id JOIN detector_connection x ON x.device_id=d.id WHERE d.id=? FOR UPDATE",id);
        if(rows.isEmpty()||token==null||!MessageDigest.isEqual(ScheduleImportService.hash(token).getBytes(java.nio.charset.StandardCharsets.US_ASCII),((String)rows.get(0).get("token_hash")).getBytes(java.nio.charset.StandardCharsets.US_ASCII)))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED,"摄像头凭证无效");
        var d=rows.get(0);if(!enabled(d))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"摄像头已禁用");return d;
    }
    @Transactional public Map<String,Object> config(long id,String token){
        var d=authorize(id,token);ObjectNode c=read(id);
        return Map.of("cameraId",id,"roomNumber",d.get("room_number"),"source",CameraConnection.playable(c),"connection",c,"configVersion",d.get("config_version"),"heartbeatSeconds",10,"reportSeconds",3);
    }
    private void version(Map<String,Object> d,JsonNode b,boolean required){
        if(required&&!b.has("configVersion")||b.has("configVersion")&&(!b.path("configVersion").isIntegralNumber()||b.path("configVersion").asLong()!=((Number)d.get("config_version")).longValue()))throw new IllegalArgumentException("配置版本已变化，请重新获取 config");
        if(!b.has("configVersion")&&((Number)d.get("config_version")).longValue()>1)throw new IllegalArgumentException("请升级或重启检测端以携带 configVersion");
    }
    @Transactional public Map<String,Object> heartbeat(long id,String token,JsonNode body){
        var d=authorize(id,token);version(d,body,true);
        String state=body.path("state").asText(),error=body.path("errorCode").asText("");
        if(!Set.of("CONNECTING","STREAMING","DISCONNECTED","ERROR","STOPPED").contains(state)||!Set.of("","OPEN_FAILED","READ_FAILED","ONVIF_FAILED","NO_FRAMES").contains(error))throw new IllegalArgumentException("设备状态或故障代码无效");
        int w=CameraConnection.integer(body,"width",0,0,16384),h=CameraConnection.integer(body,"height",0,0,16384);
        jdbc.update("UPDATE detector_connection SET heartbeat_at=NOW(),stream_state=?,error_code=?,frame_width=?,frame_height=? WHERE device_id=?",state,error,w,h,id);
        if(!state.equals("STREAMING")){
            classrooms.invalidatePeopleCount((String)d.get("room_number"));
            jdbc.update("UPDATE detector_device SET last_seen=NULL,last_count=NULL WHERE id=?",id);
        }
        return Map.of("configVersion",d.get("config_version"));
    }
    @Transactional public Map<String,Object> report(long id,String token,JsonNode body){
        var d=authorize(id,token);version(d,body,false);
        if(!body.path("count").isIntegralNumber()||!body.path("count").canConvertToInt()||!body.path("capturedAt").isIntegralNumber()||!body.path("capturedAt").canConvertToLong())throw new IllegalArgumentException("需要整数 count 与 Unix 秒 capturedAt");
        long captured=body.path("capturedAt").asLong(),now=Instant.now().getEpochSecond();
        if(captured<now-30||captured>now+10)throw new IllegalArgumentException("采集时间过期或设备时钟偏差过大");
        int count=body.path("count").asInt();
        if(count<0||count>10000)throw new IllegalArgumentException("人数须为 0–10000");
        if(d.get("last_captured")!=null&&captured<=((Number)d.get("last_captured")).longValue()){
            if(captured==((Number)d.get("last_captured")).longValue()&&Objects.equals(count,d.get("last_count")))return Map.of("duplicate",true);
            throw new IllegalArgumentException("采集时间须递增，不接受乱序或冲突上报");
        }
        classrooms.updatePeopleCount((String)d.get("room_number"),count);
        jdbc.update("UPDATE detector_device SET last_count=?,last_seen=NOW() WHERE id=?",count,id);
        jdbc.update("UPDATE detector_connection SET last_captured=?,stream_state='STREAMING',error_code='' WHERE device_id=?",captured,id);
        return Map.of("cameraId",id,"roomNumber",d.get("room_number"),"count",count);
    }
}
