package com.campus.common;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public Result<?> invalid(Exception e) { return Result.error(400, e instanceof IllegalArgumentException ? e.getMessage() : "请求格式不正确"); }
}
