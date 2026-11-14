package com.campus.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Connection settings shared by registration, partial updates and edge workers. */
public final class CameraConnection {
    private CameraConnection() {}
    public static ObjectNode normalize(JsonNode input, ObjectNode previous) {
        ObjectNode c=previous.deepCopy();
        for(String key:new String[]{"source","mode","username","password","profileToken","transport","openTimeoutMs","readTimeoutMs"})
            if(input.has(key)) c.set(key,input.get(key));
        if(input.path("clearCredentials").asBoolean(false)){c.put("username","");c.put("password","");}
        String source=c.path("source").asText("").trim();
        String mode=c.path("mode").asText("DIRECT").toUpperCase(Locale.ROOT);
        if(!mode.equals("DIRECT")&&!mode.equals("ONVIF"))throw new IllegalArgumentException("mode 仅支持 DIRECT 或 ONVIF");
        if(source.isEmpty()||source.length()>2048||source.chars().anyMatch(x->x<32||x==127))throw new IllegalArgumentException("视频源为空、过长或含控制字符");
        if(source.matches("[0-9]+")) {
            if(source.length()>2||Integer.parseInt(source)>63||mode.equals("ONVIF"))throw new IllegalArgumentException("USB 索引范围为 0–63，模式须为 DIRECT");
            c.put("username","");c.put("password","");
        } else {
            URI uri=parse(source);
            if(mode.equals("ONVIF")&&!uri.getScheme().matches("https?"))throw new IllegalArgumentException("ONVIF 设备服务地址须为 HTTP/HTTPS");
            if(uri.getRawUserInfo()!=null){
                String[] pair=uri.getRawUserInfo().split(":",2);
                c.put("username",decode(pair[0]));c.put("password",pair.length==2?decode(pair[1]):"");
                source=uri.getScheme()+"://"+uri.getRawAuthority().substring(uri.getRawAuthority().lastIndexOf('@')+1)+
                    (uri.getRawPath()==null?"":uri.getRawPath())+(uri.getRawQuery()==null?"":"?"+uri.getRawQuery());
            }
        }
        String transport=c.path("transport").asText("tcp").toLowerCase(Locale.ROOT);
        if(!transport.equals("tcp")&&!transport.equals("udp"))throw new IllegalArgumentException("RTSP transport 仅支持 tcp / udp");
        c.put("source",source);c.put("mode",mode);c.put("transport",transport);
        if(input.path("clearCredentials").asBoolean(false)){c.put("username","");c.put("password","");}
        for(String key:new String[]{"username","password","profileToken"}){
            String value=c.path(key).asText("");
            if(value.length()>256||value.chars().anyMatch(x->x<32||x==127))throw new IllegalArgumentException("设备凭证或配置标识格式无效");
            c.put(key,value);
        }
        for(String key:new String[]{"openTimeoutMs","readTimeoutMs"}){
            if(c.has(key)&&(!c.get(key).isIntegralNumber()||!c.get(key).canConvertToInt()))throw new IllegalArgumentException("超时须为整数毫秒");
            int value=c.path(key).asInt(5000);
            if(value<1000||value>30000)throw new IllegalArgumentException("连接/读取超时范围为 1000–30000 毫秒");
            c.put(key,value);
        }
        return c;
    }
    static URI parse(String source){
        try {
            URI u=new URI(source);
            if(u.getScheme()==null||!u.getScheme().matches("rtsp|rtsps|http|https")||u.getHost()==null||u.getFragment()!=null||u.getPort()==0||u.getPort()>65535||u.getPort()< -1)throw new Exception();
            return u;
        }catch(Exception e){throw new IllegalArgumentException("地址须包含合法协议、主机和端口；不支持网页播放地址、文件路径或 URL 片段");}
    }
    static String decode(String s){return URLDecoder.decode(s.replace("+","%2B"),StandardCharsets.UTF_8);}
    static String encode(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8).replace("+","%20");}
    public static String display(ObjectNode c){
        String s=c.path("source").asText();
        int q=s.indexOf('?');return q<0?s:s.substring(0,q)+"?（参数已隐藏）";
    }
    public static String playable(ObjectNode c){
        String s=c.path("source").asText(),user=c.path("username").asText();
        if(user.isEmpty()||!s.contains("://")||c.path("mode").asText().equals("ONVIF"))return s;
        int i=s.indexOf("://")+3;
        return s.substring(0,i)+encode(user)+":"+encode(c.path("password").asText())+"@"+s.substring(i);
    }
    public static String template(JsonNode body){
        String vendor=body.path("vendor").asText().toUpperCase(Locale.ROOT),host=body.path("host").asText().trim();
        if(host.isBlank()||host.matches(".*[/?#@\\s].*"))throw new IllegalArgumentException("请输入主机名、IPv4 或带方括号的 IPv6 地址");
        int port=integer(body,"port",554,1,65535),channel=integer(body,"channel",1,1,256),stream=integer(body,"stream",1,0,1);
        String base="rtsp://"+host+":"+port;
        String source=switch(vendor){
            case "HIKVISION" -> base+"/Streaming/Channels/"+channel+"0"+(stream+1);
            case "DAHUA" -> base+"/cam/realmonitor?channel="+channel+"&subtype="+stream;
            case "AXIS" -> base+"/axis-media/media.amp?camera="+channel+"&videocodec=h264";
            default -> throw new IllegalArgumentException("支持 HIKVISION / DAHUA / AXIS 模板；其他设备填写实际地址");
        };
        parse(source);return source;
    }
    static int integer(JsonNode b,String k,int def,int min,int max){
        if(!b.has(k))return def;
        if(!b.path(k).isIntegralNumber()||!b.path(k).canConvertToInt()||b.path(k).asInt()<min||b.path(k).asInt()>max)throw new IllegalArgumentException(k+" 超出允许范围");
        return b.path(k).asInt();
    }
}
