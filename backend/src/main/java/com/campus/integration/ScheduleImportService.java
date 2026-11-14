package com.campus.integration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ScheduleImportService {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private ScheduleFileReader reader;
    public record Rule(long classroomId,String roomNumber,String course,String teacher,int weekday,List<Integer> weeks,String start,String end,String fingerprint) {}
    public record Event(long classroomId,LocalDateTime start,LocalDateTime end) {}
    public record Preview(long termId,String configHash,List<Rule> rows,List<String> errors,List<String> warnings) {}
    private static LocalDateTime dateTime(Object value) {
        return value instanceof LocalDateTime ? (LocalDateTime)value : ((java.sql.Timestamp)value).toLocalDateTime();
    }
    public static String hash(String text) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    public Map<String,Object> term(long id,boolean lock) {
        var rows=jdbc.queryForList("SELECT * FROM academic_term WHERE id=?"+(lock?" FOR UPDATE":""),id);
        if(rows.isEmpty())throw new IllegalArgumentException("学期不存在");return rows.get(0);
    }
    public JsonNode config(Map<String,Object> term) {
        try{return json.readTree((String)term.get("config_json"));}catch(Exception e){throw new IllegalStateException(e);}
    }
    public void validateConfig(JsonNode c) {
        LocalDate start=LocalDate.parse(c.path("startDate").asText());int weeks=c.path("weeks").asInt();
        if(start.getDayOfWeek()!=DayOfWeek.MONDAY||weeks<1||weeks>60)throw new IllegalArgumentException("第一教学周从周一开始，学期周数为 1-60");
        if(c.path("name").asText().isBlank()||c.path("name").asText().length()>100)throw new IllegalArgumentException("请填写学期名称（最多100字）");
        if(!c.path("periods").isObject()||c.path("periods").isEmpty())throw new IllegalArgumentException("请配置节次时间");
        var times=new ArrayList<String[]>();
        c.path("periods").fields().forEachRemaining(e->{
            int n=Integer.parseInt(e.getKey());JsonNode v=e.getValue();
            if(n<1||n>30||!v.isArray()||v.size()!=2)throw new IllegalArgumentException("节次为 1-30，时间为起止时间数组");
            LocalTime a=LocalTime.parse(v.get(0).asText()),b=LocalTime.parse(v.get(1).asText());
            if(!b.isAfter(a))throw new IllegalArgumentException("节次结束时间必须晚于开始时间");
            times.add(new String[]{e.getKey(),a.toString(),b.toString()});
        });
        times.sort(Comparator.comparingInt(a->Integer.parseInt(a[0])));
        for(int i=1;i<times.size();i++)if(LocalTime.parse(times.get(i)[1]).isBefore(LocalTime.parse(times.get(i-1)[2])))throw new IllegalArgumentException("节次时间不能倒序或重叠");
        JsonNode exceptions=c.path("exceptions");
        if(!exceptions.isMissingNode()&&!exceptions.isObject())throw new IllegalArgumentException("调休配置必须为日期映射");
        exceptions.fields().forEachRemaining(e->{
            LocalDate actual=LocalDate.parse(e.getKey());
            if(actual.isBefore(start)||!actual.isBefore(start.plusWeeks(weeks)))throw new IllegalArgumentException("调休日期必须位于学期内");
            if(!e.getValue().isNull()){
                LocalDate effective=LocalDate.parse(e.getValue().asText());
                if(effective.isBefore(start)||!effective.isBefore(start.plusWeeks(weeks)))throw new IllegalArgumentException("补课来源日期必须位于学期内");
            }
        });
    }
    @Transactional
    public Map<String,Object> saveTerm(Long id,JsonNode c) throws Exception {
        validateConfig(c);
        if(id==null){
            jdbc.update("INSERT INTO academic_term(name,start_date,weeks,config_json) VALUES(?,?,?,?)",c.path("name").asText(),c.path("startDate").asText(),c.path("weeks").asInt(),json.writeValueAsString(c));
            id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        }else{
            term(id,true);
            jdbc.update("UPDATE academic_term SET name=?,start_date=?,weeks=?,config_json=? WHERE id=?",c.path("name").asText(),c.path("startDate").asText(),c.path("weeks").asInt(),json.writeValueAsString(c),id);
            rebuild(id,c);
        }
        return term(id,false);
    }
    public List<Event> events(Rule r,JsonNode c) {
        LocalDate first=LocalDate.parse(c.path("startDate").asText());int length=c.path("weeks").asInt();
        if(r.weeks().stream().anyMatch(w->w<1||w>length))throw new IllegalArgumentException("已有课程周次超出新学期范围，请先调整课程");
        List<Event> events=new ArrayList<>();
        for(LocalDate date=first;date.isBefore(first.plusWeeks(length));date=date.plusDays(1)){
            JsonNode change=c.path("exceptions").get(date.toString());
            if(change!=null&&change.isNull())continue;
            LocalDate teaching=change==null?date:LocalDate.parse(change.asText());
            int week=(int)(ChronoUnit.DAYS.between(first,teaching)/7)+1;
            if(teaching.getDayOfWeek().getValue()==r.weekday()&&r.weeks().contains(week))
                events.add(new Event(r.classroomId(),date.atTime(LocalTime.parse(r.start())),date.atTime(LocalTime.parse(r.end()))));
        }
        return events;
    }
    public Map<String,Object> preview(long termId,long user,MultipartFile file,String encoding,JsonNode columns,JsonNode aliases) throws Exception {
        var term=term(termId,false);JsonNode c=config(term);
        Map<String,Long> rooms=new HashMap<>();
        for(var row:jdbc.queryForList("SELECT id,room_number FROM classroom"))rooms.put((String)row.get("room_number"),((Number)row.get("id")).longValue());
        List<Rule> rules=new ArrayList<>();List<String> errors=new ArrayList<>(),warnings=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(var row:reader.read(file,encoding,columns)){
            try{
                String course=row.getOrDefault("course","").trim(),room=row.getOrDefault("room","").trim(),teacher=row.getOrDefault("teacher","").trim();
                room=aliases.path(room).asText(room);
                if(!rooms.containsKey(room))throw new IllegalArgumentException("未知教室「"+room+"」，请配置教室别名映射");
                if(course.isEmpty()||course.length()>200||teacher.length()>100)throw new IllegalArgumentException("课程名称为空或名称长度超限");
                int day=WeekPattern.weekday(row.getOrDefault("weekday",""));
                List<Integer> weeks=new ArrayList<>(WeekPattern.parse(row.get("weeks"),c.path("weeks").asInt()));
                List<String[]> intervals=new ArrayList<>();
                if(!row.getOrDefault("start","").isBlank()&&!row.getOrDefault("end","").isBlank()) intervals.add(new String[]{LocalTime.parse(row.get("start")).toString(),LocalTime.parse(row.get("end")).toString()});
                else {
                    String periods=row.getOrDefault("periods","").replaceAll("[第节\\[\\]\\s]","").replace('，',',').replace('、',',').replace('～','-').replace('~','-');
                    // Expand separate periods separately so a gap is never treated as occupied.
                    for(int n:WeekPattern.parse(periods,30)){
                        JsonNode period=c.path("periods").path(String.valueOf(n));
                        if(!period.isArray())throw new IllegalArgumentException("学期中未配置第 "+n+" 节时间");
                        intervals.add(new String[]{period.get(0).asText(),period.get(1).asText()});
                    }
                }
                for(String[] interval:intervals){
                    if(!LocalTime.parse(interval[1]).isAfter(LocalTime.parse(interval[0])))throw new IllegalArgumentException("结束时间须晚于开始时间");
                    String fingerprint=hash(json.writeValueAsString(List.of(room,course,teacher,day,weeks,interval[0],interval[1])));
                    if(!seen.add(fingerprint)){warnings.add(row.get("_row")+"：重复安排已合并");continue;}
                    rules.add(new Rule(rooms.get(room),room,course,teacher,day,weeks,interval[0],interval[1],fingerprint));
                }
            }catch(Exception e){errors.add(row.get("_row")+"："+(e.getMessage()==null?"无法识别该行":e.getMessage()));}
        }
        if(rules.isEmpty()&&errors.isEmpty())errors.add("文件中没有课程安排");
        if(rules.size()>20000)throw new IllegalArgumentException("展开后最多 20000 条节次规则，请分批导入");
        checkConflicts(termId,rules,c,errors);
        Preview preview=new Preview(termId,hash((String)term.get("config_json")),rules,errors,warnings);
        String id=UUID.randomUUID().toString();
        String filename=Objects.requireNonNullElse(file.getOriginalFilename(),"upload");
        jdbc.update("INSERT INTO schedule_import(id,term_id,user_id,filename,payload) VALUES(?,?,?,?,?)",id,termId,user,filename.substring(0,Math.min(255,filename.length())),json.writeValueAsString(preview));
        return Map.of("previewId",id,"valid",errors.isEmpty(),"count",rules.size(),"rows",rules.stream().limit(100).toList(),"errors",errors,"warnings",warnings,"expiresInMinutes",30);
    }
    private void checkConflicts(long termId,List<Rule> rules,JsonNode c,List<String> errors){
        Set<String> existing=new HashSet<>(jdbc.queryForList("SELECT fingerprint FROM schedule_rule WHERE term_id=?",String.class,termId));
        Map<Long,List<Event>> groups=new HashMap<>();
        for(var row:jdbc.queryForList("SELECT classroom_id,start_time,end_time FROM schedule_event WHERE start_time>=? AND start_time<?",c.path("startDate").asText(),LocalDate.parse(c.path("startDate").asText()).plusWeeks(c.path("weeks").asInt()).toString())){
            long room=((Number)row.get("classroom_id")).longValue();
            groups.computeIfAbsent(room,k->new ArrayList<>()).add(new Event(room,dateTime(row.get("start_time")),dateTime(row.get("end_time"))));
        }
        for(Rule r:rules) if(!existing.contains(r.fingerprint()))groups.computeIfAbsent(r.classroomId(),k->new ArrayList<>()).addAll(events(r,c));
        for(var list:groups.values()){
            list.sort(Comparator.comparing(Event::start));
            for(int i=1;i<list.size();i++)if(list.get(i).start().isBefore(list.get(i-1).end())){
                errors.add("教室 ID "+list.get(i).classroomId()+" 在 "+list.get(i).start()+" 有课程时间冲突");break;
            }
        }
    }
    @Transactional
    public Map<String,Object> commit(String id,long user) throws Exception {
        var batches=jdbc.queryForList("SELECT * FROM schedule_import WHERE id=? AND user_id=? FOR UPDATE",id,user);
        if(batches.isEmpty())throw new IllegalArgumentException("预览不存在或不属于当前管理员");
        var batch=batches.get(0);
        if("COMMITTED".equals(batch.get("state")))return Map.of("batchId",id,"alreadyCommitted",true);
        if(!"PREVIEW".equals(batch.get("state")))throw new IllegalArgumentException("该导入已撤销");
        if(dateTime(batch.get("created_at")).isBefore(LocalDateTime.now().minusMinutes(30)))throw new IllegalArgumentException("预览已过期，请重新上传");
        Preview p=json.readValue((String)batch.get("payload"),Preview.class);var term=term(p.termId(),true);JsonNode c=config(term);
        if(!p.errors().isEmpty()||!p.configHash().equals(hash((String)term.get("config_json"))))throw new IllegalArgumentException("预览存在错误或学期配置已变化，请重新预览");
        for(long room:p.rows().stream().map(Rule::classroomId).distinct().sorted().toList()) jdbc.queryForList("SELECT id FROM classroom WHERE id=? FOR UPDATE",room);
        List<String> errors=new ArrayList<>();checkConflicts(p.termId(),p.rows(),c,errors);
        if(!errors.isEmpty())throw new IllegalArgumentException(errors.get(0));
        int inserted=0;
        for(Rule r:p.rows()){
            if(jdbc.queryForObject("SELECT COUNT(*) FROM schedule_rule WHERE term_id=? AND fingerprint=?",Integer.class,p.termId(),r.fingerprint())>0)continue;
            jdbc.update("INSERT INTO schedule_rule(term_id,classroom_id,course_name,teacher,weekday,weeks_json,start_time,end_time,fingerprint,batch_id) VALUES(?,?,?,?,?,?,?,?,?,?)",p.termId(),r.classroomId(),r.course(),r.teacher(),r.weekday(),json.writeValueAsString(r.weeks()),r.start(),r.end(),r.fingerprint(),id);
            long ruleId=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
            insertEvents(ruleId,events(r,c));inserted++;
        }
        jdbc.update("UPDATE schedule_import SET state='COMMITTED',committed_at=NOW() WHERE id=?",id);
        return Map.of("batchId",id,"insertedRules",inserted,"duplicateRules",p.rows().size()-inserted);
    }
    private void insertEvents(long rule,List<Event> events){
        for(Event event:events){
            int reservations=jdbc.queryForObject("SELECT COUNT(*) FROM reservation WHERE classroom_id=? AND status IN ('PENDING','APPROVED','CONFIRMED') AND start_time<? AND end_time>?",Integer.class,event.classroomId(),event.end(),event.start());
            if(reservations>0)throw new IllegalArgumentException("课程与已有预约冲突：教室ID "+event.classroomId()+" "+event.start());
            int occupied=jdbc.queryForObject("SELECT COUNT(*) FROM schedule_event WHERE classroom_id=? AND start_time<? AND end_time>?",Integer.class,event.classroomId(),event.end(),event.start());
            if(occupied>0)throw new IllegalArgumentException("课程或调休造成教室占用冲突："+event.start());
            jdbc.update("INSERT INTO schedule_event(rule_id,classroom_id,start_time,end_time) VALUES(?,?,?,?)",rule,event.classroomId(),event.start(),event.end());
        }
    }
    private void rebuild(long termId,JsonNode c) throws Exception {
        var rows=jdbc.queryForList("SELECT r.*,c.room_number FROM schedule_rule r JOIN classroom c ON c.id=r.classroom_id WHERE term_id=?",termId);
        for(long room:rows.stream().map(r->((Number)r.get("classroom_id")).longValue()).distinct().sorted().toList()) jdbc.queryForList("SELECT id FROM classroom WHERE id=? FOR UPDATE",room);
        jdbc.update("DELETE e FROM schedule_event e JOIN schedule_rule r ON r.id=e.rule_id WHERE r.term_id=?",termId);
        for(var row:rows){
            Rule r=new Rule(((Number)row.get("classroom_id")).longValue(),(String)row.get("room_number"),(String)row.get("course_name"),(String)row.get("teacher"),((Number)row.get("weekday")).intValue(),json.readValue((String)row.get("weeks_json"),new TypeReference<List<Integer>>(){}),row.get("start_time").toString(),row.get("end_time").toString(),(String)row.get("fingerprint"));
            insertEvents(((Number)row.get("id")).longValue(),events(r,c));
        }
    }
    @Transactional
    public void rollback(String id){
        var rows=jdbc.queryForList("SELECT term_id FROM schedule_import WHERE id=?",id);
        if(rows.isEmpty())throw new IllegalArgumentException("导入批次不存在");term(((Number)rows.get(0).get("term_id")).longValue(),true);
        jdbc.update("DELETE e FROM schedule_event e JOIN schedule_rule r ON r.id=e.rule_id WHERE r.batch_id=?",id);
        jdbc.update("DELETE FROM schedule_rule WHERE batch_id=?",id);
        jdbc.update("UPDATE schedule_import SET state='ROLLED_BACK' WHERE id=?",id);
    }
}
