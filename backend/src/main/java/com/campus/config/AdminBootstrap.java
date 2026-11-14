package com.campus.config;
import com.campus.util.PasswordHash;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public class AdminBootstrap implements ApplicationRunner {
    @Autowired private JdbcTemplate jdbc;
    @Value("${BOOTSTRAP_ADMIN_USERNAME:}") private String username;
    @Value("${BOOTSTRAP_ADMIN_PASSWORD:}") private String password;
    public void run(ApplicationArguments args){
        if(jdbc.queryForObject("SELECT COUNT(*) FROM user WHERE role='ADMIN'",Integer.class)>0)return;
        if(username.isBlank()||password.length()<12)throw new IllegalStateException("Empty deployment: set BOOTSTRAP_ADMIN_USERNAME and BOOTSTRAP_ADMIN_PASSWORD (at least 12 characters)");
        jdbc.update("INSERT INTO user(username,password,role) VALUES(?,?,'ADMIN')",username,PasswordHash.encode(password));
    }
}
