package com.campus.service;

import com.campus.dto.LoginRequest;
import com.campus.dto.LoginResponse;
import com.campus.dto.RegisterRequest;
import com.campus.entity.User;
import com.campus.mapper.UserMapper;
import com.campus.util.JwtUtil;
import com.campus.util.PasswordHash;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.concurrent.TimeUnit;

@Service
public class UserService {
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    public LoginResponse login(LoginRequest request) {
        User user = userMapper.findByUsername(request.getUsername());
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }

        if (!PasswordHash.matches(request.getPassword(),user.getPassword())) {
            throw new RuntimeException("密码错误");
        }

        if(!user.getPassword().startsWith("pbkdf2$")) userMapper.updatePassword(user.getId(),PasswordHash.encode(request.getPassword()));
        String token = jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole());
        redisTemplate.opsForValue().set("token:" + user.getId(), token, 24, TimeUnit.HOURS);

        return new LoginResponse(token, user.getUsername(), user.getRole(), user.getId());
    }

    public User register(RegisterRequest request) {
        if (!StringUtils.hasText(request.getUsername()) || !StringUtils.hasText(request.getPassword())) {
            throw new RuntimeException("用户名和密码不能为空");
        }

        User existingUser = userMapper.findByUsername(request.getUsername());
        if (existingUser != null) {
            throw new RuntimeException("用户名已存在");
        }

        User user = new User();
        user.setUsername(request.getUsername());
        if(request.getPassword().length()<8||request.getPassword().length()>128)throw new IllegalArgumentException("密码长度应为 8-128 位");
        user.setPassword(PasswordHash.encode(request.getPassword()));
        user.setPhone(request.getPhone());
        user.setRole("USER");

        userMapper.insert(user);
        user.setPassword(null);
        return user;
    }

    public User getProfile(Long userId) {
        User user = userMapper.findById(userId);
        if (user != null) {
            user.setPassword(null);
        }
        return user;
    }

    public User findById(Long userId) {
        return userMapper.findById(userId);
    }
}
