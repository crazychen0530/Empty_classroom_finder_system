package com.campus.integration;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class CameraConnectionTest {
    private final ObjectMapper json=new ObjectMapper();
    @Test void credentialsRoundTripAndRedaction() throws Exception {
        var c=CameraConnection.normalize(json.readTree("{\"source\":\"rtsp://alice:p%40ss%2Bword@192.168.1.2:554/live?token=secret\"}"),json.createObjectNode());
        assertEquals("p@ss+word",c.path("password").asText());
        assertFalse(CameraConnection.display(c).contains("secret"));
        assertFalse(CameraConnection.display(c).contains("alice"));
        assertEquals("rtsp://alice:p%40ss%2Bword@192.168.1.2:554/live?token=secret",CameraConnection.playable(c));
        var updated=CameraConnection.normalize(json.readTree("{\"transport\":\"udp\"}"),c);
        assertEquals(c.path("password"),updated.path("password"));
        assertEquals("tcp",c.path("transport").asText());
    }
    @Test void vendorChannels() throws Exception {
        assertEquals("rtsp://192.168.1.2:554/Streaming/Channels/202",CameraConnection.template(json.readTree("{\"vendor\":\"HIKVISION\",\"host\":\"192.168.1.2\",\"channel\":2}")));
        assertEquals("rtsp://[::1]:554/cam/realmonitor?channel=1&subtype=0",CameraConnection.template(json.readTree("{\"vendor\":\"DAHUA\",\"host\":\"[::1]\",\"stream\":0}")));
        assertThrows(IllegalArgumentException.class,()->CameraConnection.template(json.readTree("{\"vendor\":\"DAHUA\",\"host\":\"victim@other\"}")));
    }
    @Test void rejectsUnsupportedInputs() throws Exception {
        for(String source:new String[]{"file:///etc/passwd","rtsp://","http://host:99999/live","64","rtsp://host/live#fragment"})
            assertThrows(IllegalArgumentException.class,()->CameraConnection.normalize(json.createObjectNode().put("source",source),json.createObjectNode()));
        assertThrows(IllegalArgumentException.class,()->CameraConnection.normalize(json.readTree("{\"source\":\"rtsp://host/live\",\"mode\":\"ONVIF\"}"),json.createObjectNode()));
        assertThrows(IllegalArgumentException.class,()->CameraConnection.normalize(json.readTree("{\"source\":\"0\",\"readTimeoutMs\":1.5}"),json.createObjectNode()));
    }
    @Test void encryptionIsBoundToDeviceAndRejectsWrongKey(){
        String key=Base64.getEncoder().encodeToString(new byte[32]);
        var secrets=new CameraSecrets(key);String plain="rtsp://alice:password@camera/live";
        String encrypted=secrets.encrypt(plain,10);
        assertFalse(encrypted.contains("password"));assertEquals(plain,secrets.decrypt(encrypted,10));
        assertNotEquals(encrypted,secrets.encrypt(plain,10));
        assertThrows(IllegalStateException.class,()->secrets.decrypt(encrypted,11));
        byte[] other=new byte[32];other[0]=1;
        assertThrows(IllegalStateException.class,()->new CameraSecrets(Base64.getEncoder().encodeToString(other)).decrypt(encrypted,10));
    }
}
