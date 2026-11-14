package com.campus.integration;

import java.util.*;
import java.util.regex.*;

public final class WeekPattern {
    private WeekPattern() {}
    public static SortedSet<Integer> parse(String value, int maxWeeks) {
        if(value==null || value.isBlank()) throw new IllegalArgumentException("周次不能为空");
        String s=value.replaceAll("\\s", "").replace('（','(').replace('）',')').replace('，',',').replace('、',',')
            .replace('；',';').replace('～','-').replace('~','-').replace('－','-').replace('—','-').replace("至","-");
        SortedSet<Integer> result=new TreeSet<>();
        // A qualifier applies to its own segment: 1-8(单),10-16(双).
        for(String part:s.split("[;,]")) {
            boolean odd=part.contains("单"), even=part.contains("双");
            if(odd&&even) throw new IllegalArgumentException("同一周次段不能同时为单双周");
            String range=part.replaceAll("[第周()单双]","");
            if(!range.matches("\\d{1,2}(-\\d{1,2})?")) throw new IllegalArgumentException("无法识别周次："+value);
            String[] limits=range.split("-"); int from=Integer.parseInt(limits[0]),to=Integer.parseInt(limits[limits.length-1]);
            if(from<1||to>maxWeeks||from>to) throw new IllegalArgumentException("周次超出学期范围："+value);
            for(int n=from;n<=to;n++) if((!odd||n%2==1)&&(!even||n%2==0)) result.add(n);
        }
        if(result.isEmpty()) throw new IllegalArgumentException("周次解析结果为空");
        return result;
    }
    public static int weekday(String raw) {
        String s=raw.trim().replace("星期","").replace("周","").replace("礼拜","");
        int index="一二三四五六日".indexOf(s);
        int day=s.equals("天")?7:index>=0&&s.length()==1?index+1:Integer.parseInt(s);
        if(day<1||day>7) throw new IllegalArgumentException("星期必须为 1-7");
        return day;
    }
}
