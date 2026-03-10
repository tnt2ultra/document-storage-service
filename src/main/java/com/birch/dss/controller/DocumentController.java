package com.birch.dss.controller;

import com.birch.dss.service.DocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * REST-контроллер для управления XML-документами.
 * 
 * <p>Этот контроллер предоставляет два основных эндпоинта:</p>
 * <ul>
 *     <li>{@code POST /api/v1/documents} - сохранение XML-документа</li>
 *     <li>{@code GET /api/v1/documents/{storageType}/{id}} - получение документа</li>
 * </ul>
 * 
 * <p>Контроллер использует реактивный стек WebFlux и возвращает реактивные типы (Mono)
 * для обеспечения неблокирующей обработки запросов.</p>
 * 
 * <p>Все эндпоинты документированы через OpenAPI/Swagger для удобства интеграции.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see DocumentService
 * @see org.springframework.web.bind.annotation.RestController
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
@Tag(name = "Document Storage", description = "API для хранения и получения XML-документов")
public class DocumentController {

    /**
     * Сервис бизнес-логики для управления документами.
     */
    private final DocumentService documentService;

    /**
     * Сохраняет XML-документ в базу данных.
     * 
     * <p>Этот эндпоинт принимает XML-документ в теле запроса, выполняет его очистку
     * (удаление подписей и бинарных данных), определяет тип хранилища и сохраняет
     * документ в базу данных.</p>
     * 
     * <p>Процесс обработки:</p>
     * <ol>
     *     <li>Чтение XML из тела запроса</li>
     *     <li>Извлечение имени корневого элемента</li>
     *     <li>Определение типа хранилища (storage_type)</li>
     *     <li>Очистка XML от подписей и Base64 данных</li>
     *     <li>Генерация уникального ID (Snowflake)</li>
     *     <li>Сохранение в PostgreSQL</li>
     * </ol>
     * 
     * @param xmlContent содержимое XML-документа из тела запроса
     * @return реактивный поток с информацией о сохраненном документе
     *         (storageType и id)
     * 
     * @apiNote 
     * <ul>
     *     <li>Максимальный размер запроса: 10MB (настраивается в application.yml)</li>
     *     <li>Content-Type должен быть application/xml или text/xml</li>
     *     <li>Подписи и бинарные данные будут удалены перед сохранением</li>
     * </ul>
     */
    @PostMapping(consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
    @Operation(
        summary = "Сохранить XML-документ",
        description = "Принимает XML-документ, очищает его от подписей и бинарных данных, " +
                      "и сохраняет в базу данных. Возвращает storageType и уникальный ID."
    )
    @ApiResponses(value = {
        @ApiResponse(responseCode = "201", description = "Документ успешно сохранен",
            content = @Content(schema = @Schema(implementation = SaveDocumentResponse.class))),
        @ApiResponse(responseCode = "400", description = "Некорректный XML или не определен тип хранилища",
            content = @Content),
        @ApiResponse(responseCode = "500", description = "Внутренняя ошибка сервера",
            content = @Content)
    })
    public Mono<ResponseEntity<Map<String, Object>>> saveDocument(
            @RequestBody String xmlContent) {
        
        log.info("Received request to save document, content length: {}", 
                 xmlContent != null ? xmlContent.length() : 0);

        return documentService.saveDocument(xmlContent)
                .map(response -> {
                    Map<String, Object> responseBody = Map.of(
                        "storageType", response.storageType(),
                        "id", response.id()
                    );
                    return ResponseEntity.status(HttpStatus.CREATED).body(responseBody);
                });
    }

    /**
     * Получает XML-документ по идентификатору и типу хранилища.
     * 
     * <p>Этот эндпоинт возвращает ранее сохраненный XML-документ в исходном формате.
     * Документ возвращается в том виде, в котором он был сохранен (после очистки).</p>
     * 
     * <p>Поиск выполняется по составному ключу (storageType + id) с использованием
     * индекса {@code idx_documents_type_id} для оптимизации производительности.</p>
     * 
     * @param storageType код типа хранилища (из пути URL)
     * @param id уникальный идентификатор документа (из пути URL)
     * @return реактивный поток с XML-содержимым документа
     * 
     * @apiNote 
     * <ul>
     *     <li>Content-Type ответа: application/xml</li>
     *     <li>Возвращает 404 если документ не найден</li>
     *     <li>Документ возвращается в очищенном виде (без подписей)</li>
     * </ul>
     */
    @GetMapping(value = "/{storageType}/{id}", produces = MediaType.APPLICATION_XML_VALUE)
    @Operation(
        summary = "Получить XML-документ",
        description = "Возвращает ранее сохраненный XML-документ по storageType и ID. " +
                      "Документ возвращается в очищенном виде (без подписей и бинарных данных)."
    )
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Документ успешно найден",
            content = @Content(mediaType = MediaType.APPLICATION_XML_VALUE)),
        @ApiResponse(responseCode = "404", description = "Документ не найден",
            content = @Content),
        @ApiResponse(responseCode = "500", description = "Внутренняя ошибка сервера",
            content = @Content)
    })
    public Mono<ResponseEntity<String>> getDocument(
            @PathVariable Long storageType,
            @PathVariable Long id) {
        
        log.info("Received request to get document: storageType={}, id={}", storageType, id);

        return documentService.getDocument(storageType, id)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    /**
     * DTO для документации Swagger ответа при сохранении документа.
     * 
     * <p>Используется только для генерации OpenAPI спецификации.
     * Фактический ответ формируется как Map в методе saveDocument.</p>
     */
    public record SaveDocumentResponse(
        @Schema(description = "Код типа хранилища", example = "101")
        Long storageType,
        
        @Schema(description = "Уникальный идентификатор документа (Snowflake)", example = "58392019283740192")
        Long id
    ) {}
}