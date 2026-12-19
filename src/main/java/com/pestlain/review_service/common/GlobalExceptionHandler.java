package com.pestlain.review_service.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;


@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail handleNotFound(NotFoundException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Ресурс не найден");
        return problem;
    }
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleUnauthenticated(AuthenticationException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Требуется аутентификация");
        problem.setTitle("Не аутентифицирован");
        return problem;
    }
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Недостаточно прав");
        problem.setTitle("Доступ запрещен");
        return problem;
    }
    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail handleAuthFailure(AuthenticationException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Неверный пароль или username");
        problem.setTitle("Аутентификация не пройдена");
        return problem;
    }
    @ExceptionHandler(ConflictException.class)
    public ProblemDetail handleConflict(ConflictException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Данные уже обработаны");
        problem.setTitle("Конфликт данных");
        return problem;
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIncorrectInput(IllegalArgumentException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Некорректный ввод");
        problem.setTitle("Некорректно введены данные");
        return problem;
    }
    @ExceptionHandler(IdempotencyMismatchException.class)
    public ProblemDetail handleIdempotencyMismatch(IdempotencyMismatchException e){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, "Несовпадение хэша у ключа идемпотентности");
        problem.setTitle("Неверный хэш");
        return problem;
    }




}
