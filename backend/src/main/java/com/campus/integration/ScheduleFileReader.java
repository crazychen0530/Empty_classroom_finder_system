package com.campus.integration;

import com.fasterxml.jackson.databind.*;
import org.apache.commons.csv.*;
import org.apache.poi.ss.usermodel.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.*;
import java.util.*;

@Component
public class ScheduleFileReader {
    private static final Map<String,List<String>> ALIASES=Map.of(
        "course",List.of("课程名称","课程名","课程","course","coursename","kcmc"),
        "room",List.of("教室","教室号","上课地点","上课教室","场地名称","room","roomnumber","cdmc","jsmc"),
        "teacher",List.of("教师","任课教师","教师姓名","teacher","xm","jsxm"),
        "weekday",List.of("星期","星期几","上课星期","weekday","dayofweek","xqj"),
        "weeks",List.of("周次","上课周次","周数","weeks","weekrange","zcd","zc"),
        "periods",List.of("节次","上课节次","periods","jcs","jc"),
        "start",List.of("开始时间","上课开始时间","start","starttime"),
        "end",List.of("结束时间","下课时间","end","endtime")
    );
    private String canonical(String key,JsonNode mapping) {
        if(mapping!=null) for(String field:ALIASES.keySet()) if(mapping.path(field).asText().equals(key)) return field;
        String normalized=key.replaceAll("[\\s\\uFEFF]","").toLowerCase(Locale.ROOT);
        for(var entry:ALIASES.entrySet()) if(entry.getValue().contains(normalized)) return entry.getKey();
        return "";
    }
    public List<Map<String,String>> read(MultipartFile file,String encoding,JsonNode mapping) throws Exception {
        String name=Objects.requireNonNullElse(file.getOriginalFilename(),"").toLowerCase(Locale.ROOT);
        if(file.isEmpty()||file.getSize()>5*1024*1024) throw new IllegalArgumentException("请选择不超过 5 MB 的课表文件");
        if(!List.of("UTF-8","GB18030").contains(encoding)) throw new IllegalArgumentException("编码仅支持 UTF-8 或 GB18030");
        byte[] bytes=file.getBytes();
        if(name.endsWith(".json")) {
            JsonNode tree=new ObjectMapper().readTree(bytes);
            if(tree.has("kbList")) tree=tree.get("kbList");
            else if(tree.has("data")&&tree.get("data").isArray()) tree=tree.get("data");
            if(!tree.isArray()) throw new IllegalArgumentException("JSON 需要数组或 kbList/data 数组");
            List<Map<String,String>> rows=new ArrayList<>();int i=0;
            for(JsonNode node:tree) {
                if(++i>10000) throw new IllegalArgumentException("最多 10000 条课程安排");
                Map<String,String> row=new LinkedHashMap<>();row.put("_row","JSON "+i);
                node.fields().forEachRemaining(e->{String key=canonical(e.getKey(),mapping);if(!key.isEmpty())row.put(key,e.getValue().asText());});
                rows.add(row);
            }
            return rows;
        }
        List<List<String>> table=new ArrayList<>();
        String text=null;
        boolean excel=name.endsWith(".xlsx")||name.endsWith(".xls");
        boolean html=name.endsWith(".html")||name.endsWith(".htm")||(name.endsWith(".xls")&&new String(bytes,0,Math.min(200,bytes.length),StandardCharsets.US_ASCII).trim().startsWith("<"));
        if(html) {
            text=new String(bytes,Charset.forName(encoding));
            var doc=Jsoup.parse(text);
            for(Element tr:doc.select("table tr")) {
                List<String> row=new ArrayList<>();
                for(Element cell:tr.children()) if(cell.tagName().equals("td")||cell.tagName().equals("th"))row.add(cell.text());
                table.add(row);if(table.size()>10050)throw new IllegalArgumentException("文件行数过多");
            }
        } else if(excel) {
            try(Workbook workbook=WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                DataFormatter format=new DataFormatter(Locale.ROOT);
                for(Sheet sheet:workbook) {
                    for(Row row:sheet) {
                        if(row.getLastCellNum()>200)throw new IllegalArgumentException("表格超过 200 列");
                        List<String> cells=new ArrayList<>();
                        for(int c=0;c<row.getLastCellNum();c++)cells.add(format.formatCellValue(row.getCell(c)));
                        table.add(cells);if(table.size()>10050)throw new IllegalArgumentException("文件行数过多");
                    }
                }
            }
        } else if(name.endsWith(".csv")) {
            text=new String(bytes,Charset.forName(encoding));
            try(CSVParser parser=CSVFormat.RFC4180.parse(new StringReader(text))) {
                for(CSVRecord record:parser) {List<String> row=new ArrayList<>();record.forEach(row::add);table.add(row);if(table.size()>10050)throw new IllegalArgumentException("文件行数过多");}
            }
        } else throw new IllegalArgumentException("支持 CSV、XLS、XLSX、HTML 列表和 JSON；PDF/图片/ICS 请先转换为模板，矩阵表请导出列表形式");
        List<Map<String,String>> result=new ArrayList<>();Map<Integer,String> headers=null;
        for(int i=0;i<table.size();i++) {
            List<String> cells=table.get(i);Map<Integer,String> found=new LinkedHashMap<>();
            for(int c=0;c<cells.size();c++){String key=canonical(cells.get(c),mapping);if(!key.isEmpty())found.put(c,key);}
            if(found.containsValue("course")&&found.containsValue("room")){headers=found;continue;}
            if(cells.stream().allMatch(String::isBlank))continue;
            if(headers==null)continue;
            Map<String,String> row=new LinkedHashMap<>();row.put("_row","第 "+(i+1)+" 行");
            for(var entry:headers.entrySet())row.put(entry.getValue(),entry.getKey()<cells.size()?cells.get(entry.getKey()).trim():"");
            result.add(row);
        }
        if(headers==null)throw new IllegalArgumentException("未识别到列表表头：至少需要课程名称、教室、星期、周次及节次或起止时间。矩阵课表请导出列表或使用模板。");
        return result;
    }
}
