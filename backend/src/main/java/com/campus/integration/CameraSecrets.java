package com.campus.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Component
public class CameraSecrets {
    private final SecretKeySpec key;
    public CameraSecrets(@Value("${CAMERA_SECRET_KEY}") String value){
        byte[] bytes;
        try{bytes=Base64.getDecoder().decode(value);}catch(Exception e){throw new IllegalArgumentException("CAMERA_SECRET_KEY 须为 32 字节随机密钥的 Base64 编码");}
        if(bytes.length!=32)throw new IllegalArgumentException("CAMERA_SECRET_KEY 须为 32 字节随机密钥的 Base64 编码");
        key=new SecretKeySpec(bytes,"AES");
    }
    public String encrypt(String plain,long id){
        try{
            byte[] nonce=new byte[12];new SecureRandom().nextBytes(nonce);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,nonce));c.updateAAD(Long.toString(id).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(nonce)+"."+Base64.getEncoder().encodeToString(c.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
        }catch(Exception e){throw new IllegalStateException("无法加密设备配置");}
    }
    public String decrypt(String encrypted,long id){
        try{
            String[] parts=encrypted.split("\\.");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.getDecoder().decode(parts[0])));c.updateAAD(Long.toString(id).getBytes(StandardCharsets.UTF_8));
            return new String(c.doFinal(Base64.getDecoder().decode(parts[1])),StandardCharsets.UTF_8);
        }catch(Exception e){throw new IllegalStateException("无法解密设备配置；请恢复原 CAMERA_SECRET_KEY，勿重新生成密钥");}
    }
}
