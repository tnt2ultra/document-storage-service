package com.birch.dss.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Глобальный обработчик исключений для REST API.
 * 
 * <p>Этот класс перехватывает все исключения, выброшенные контроллерами,
 * и возвращает стандартизированные ответы с кодами HTTP статусов.</p>
 * 
 * <p>Поддерживаемые исключения:</p>
 * <ul>
 *     <li>{@link DocumentNotFoundException} - 404 Not Found</li>
 *     <li>{@link IllegalArgumentException} - 400 Bad Request</li>
 *     <li>Все остальные - 500 Internal Server Error</li>
 * </ul>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see RestControllerAdvice
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Обрабатывает исключение отсутствия документа.
     * 
     * @param exception исключение DocumentNotFoundException
     * @return ResponseEntity с кодом 404 и информацией об ошибке
     */
    @ExceptionHandler(DocumentNotFoundException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleDocumentNotFound(
            DocumentNotFoundException exception) {
        
        log.warn("Document not found: storageType={}, id={}", 
                 exception.getStorageType(), exception.getId());

        Map<String, Object> errorResponse = createErrorResponse(
                HttpStatus.NOT_FOUND.value(),
                "Document not found",
                exception.getMessage()
        );

        return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse));
    }

    /**
     * Обрабатывает исключения некорректных аргументов.
     * 
     * @param exception исключение IllegalArgumentException
     * @return ResponseEntity с кодом 400 и информацией об ошибке
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleIllegalArgument(
            IllegalArgumentException exception) {
        
        log.warn("Invalid argument: {}", exception.getMessage());

        Map<String, Object> errorResponse = createErrorResponse(
                HttpStatus.BAD_REQUEST.value(),
                "Invalid request",
                exception.getMessage()
        );

        return Mono.just(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse));
    }

    /**
     * Обрабатывает исключения валидации данных.
     * 
     * @param exception исключение WebExchangeBindException
     * @return ResponseEntity с кодом 400 и информацией об ошибках валидации
     */
    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleValidationExceptions(
            WebExchangeBindException exception) {
        
        log.warn("Validation failed: {}", exception.getMessage());

        Map<String, Object> errorResponse = createErrorResponse(
                HttpStatus.BAD_REQUEST.value(),
                "Validation failed",
                exception.getMessage()
        );

        return Mono.just(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse));
    }

    /**
     * Обрабатывает все остальные необработанные исключения.
     * 
     * @param exception любое необработанное исключение
     * @return ResponseEntity с кодом 500 и информацией об ошибке
     */
    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<Map<String, Object>>> handleGenericException(
            Exception exception) {
        
        log.error("Unexpected error occurred", exception);

        Map<String, Object> errorResponse = createErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal server error",
                "An unexpected error occurred. Please contact support."
        );

        return Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse));
    }

    /**
     * Создает стандартизированный ответ с информацией об ошибке.
     * 
     * @param status код HTTP статуса
     * @param error краткое описание ошибки
     * @param message подробное сообщение об ошибке
     * @return Map с информацией об ошибке
     */
    private Map<String, Object> createErrorResponse(int status, String error, String message) {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("timestamp", Instant.now().toString());
        errorResponse.put("status", status);
        errorResponse.put("error", error);
        errorResponse.put("message", message);
        return errorResponse;
    }
}