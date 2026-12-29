package ru.x5.practice.fleet.api;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

public class ApiException extends RuntimeException {
    private final int status;
    private final String code;

    public ApiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiException invalid(String parameter) {
        return new ApiException(400, "INVALID_PARAMETER", "Проверьте параметр " + parameter);
    }

    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(ApiException.class)
        ResponseEntity<?> handle(ApiException error) {
            return ResponseEntity.status(error.status).body(
                    Map.of("error", Map.of("code", error.code, "message", error.getMessage())));
        }
    }
}
