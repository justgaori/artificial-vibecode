package com.promptbench.web;

import com.promptbench.llm.LlmException;
import com.promptbench.service.BadRequestException;
import com.promptbench.service.ConflictException;
import com.promptbench.service.NotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<Map<String, String>> notFound(NotFoundException e) { return err(HttpStatus.NOT_FOUND, e.getMessage()); }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<Map<String, String>> conflict(ConflictException e) { return err(HttpStatus.CONFLICT, e.getMessage()); }

    @ExceptionHandler({BadRequestException.class, IllegalArgumentException.class})
    ResponseEntity<Map<String, String>> bad(RuntimeException e) { return err(HttpStatus.BAD_REQUEST, e.getMessage()); }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException e) {
        return err(HttpStatus.BAD_REQUEST, "요청 본문(JSON)을 읽을 수 없습니다.");
    }

    @ExceptionHandler(com.promptbench.service.UserService.ApiUnauthorized.class)
    ResponseEntity<Map<String, String>> unauthorized(RuntimeException e) { return err(HttpStatus.UNAUTHORIZED, e.getMessage()); }

    @ExceptionHandler(ForbiddenException.class)
    ResponseEntity<Map<String, String>> forbidden(ForbiddenException e) { return err(HttpStatus.FORBIDDEN, e.getMessage()); }

    @ExceptionHandler(LlmException.class)
    ResponseEntity<Map<String, String>> llm(LlmException e) { return err(HttpStatus.BAD_GATEWAY, e.getMessage()); }

    private static ResponseEntity<Map<String, String>> err(HttpStatus status, String msg) {
        return ResponseEntity.status(status).body(Map.of("error", msg == null ? status.getReasonPhrase() : msg));
    }

    public static class ForbiddenException extends RuntimeException {
        public ForbiddenException(String m) { super(m); }
    }
}
