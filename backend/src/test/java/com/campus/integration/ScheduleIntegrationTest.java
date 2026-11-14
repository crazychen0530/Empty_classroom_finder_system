package com.campus.integration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.mock.web.MockMultipartFile;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.ByteArrayOutputStream;

class ScheduleIntegrationTest {
    @Test void splitSemesterAndParity(){
        assertEquals(List.of(1,3,5,7),new ArrayList<>(WeekPattern.parse("第1-8周(单)",20)));
        assertEquals(List.of(10,12,14,16),new ArrayList<>(WeekPattern.parse("9-16双周",20)));
        assertEquals(List.of(1,3,5,8,10,12),new ArrayList<>(WeekPattern.parse("1-5(单),8-12(双)",20)));
        assertEquals(List.of(1,2,5,8),new ArrayList<>(WeekPattern.parse("1-2,5,8",20)));
    }
    @ParameterizedTest @CsvSource({"0-2","9-1","1-61","1-8单双周","待定","1-16(单)错误"})
    void rejectsUnknownWeeks(String text){assertThrows(IllegalArgumentException.class,()->WeekPattern.parse(text,20));}
    @Test void holidayAndMakeup() throws Exception {
        var json=new ObjectMapper();
        var config=json.readTree("{\"name\":\"Test\",\"startDate\":\"2026-09-07\",\"weeks\":4,\"periods\":{\"1\":[\"08:00\",\"08:45\"]},\"exceptions\":{\"2026-09-07\":null,\"2026-09-12\":\"2026-09-07\"}}");
        var service=new ScheduleImportService();service.validateConfig(config);
        var rule=new ScheduleImportService.Rule(1,"001","Course","Teacher",1,List.of(1,3),"08:00","08:45","hash");
        var events=service.events(rule,config);
        assertEquals(List.of(LocalDate.of(2026,9,12),LocalDate.of(2026,9,21)),events.stream().map(e->e.start().toLocalDate()).toList());
        assertEquals(45,java.time.temporal.ChronoUnit.MINUTES.between(events.get(0).start(),events.get(0).end()));
    }
    @Test void csvQuotedWeeksAndLeadingZeros() throws Exception {
        var data="课程名称,教室,星期,周次,节次\n测试,060101,星期一,\"1-8,10-16\",1-2\n";
        var reader=new ScheduleFileReader();var empty=new ObjectMapper().createObjectNode();
        var rows=reader.read(new MockMultipartFile("file","test.csv","text/csv",data.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"UTF-8",empty);
        assertEquals("060101",rows.get(0).get("room"));assertEquals("1-8,10-16",rows.get(0).get("weeks"));
    }
    @Test void excelAndCustomHeaders() throws Exception {
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var sheet=wb.createSheet("课表");var row=sheet.createRow(0);
            String[] header={"科目","地点","星期","周次","节次"};for(int i=0;i<header.length;i++)row.createCell(i).setCellValue(header[i]);
            row=sheet.createRow(1);String[] values={"测试","060101","周一","1-8(单)","1-2"};for(int i=0;i<values.length;i++)row.createCell(i).setCellValue(values[i]);wb.write(out);
            var map=new ObjectMapper().readTree("{\"course\":\"科目\",\"room\":\"地点\"}");
            var rows=new ScheduleFileReader().read(new MockMultipartFile("file","t.xlsx","application/octet-stream",out.toByteArray()),"UTF-8",map);
            assertEquals("060101",rows.get(0).get("room"));
        }
    }
    @Test void htmlDisguisedAsXls() throws Exception {
        String html="<table><tr><th>课程名称</th><th>教室</th><th>周次</th></tr><tr><td>测试</td><td>060101</td><td>1-8单周</td></tr></table>";
        var rows=new ScheduleFileReader().read(new MockMultipartFile("file","t.xls","application/octet-stream",html.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"UTF-8",new ObjectMapper().createObjectNode());
        assertEquals("测试",rows.get(0).get("course"));
    }
    @Test void rejectsMatrixRatherThanGuessing(){
        var file=new MockMultipartFile("file","grid.csv","text/csv","节次,星期一,星期二\n1,高数,英语".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class,()->new ScheduleFileReader().read(file,"UTF-8",new ObjectMapper().createObjectNode()));
    }
}
