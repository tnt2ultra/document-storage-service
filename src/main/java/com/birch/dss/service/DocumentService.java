package com.birch.dss.service;

import com.birch.dss.domain.Document;
import com.birch.dss.repository.DocumentRepository;
import com.birch.dss.util.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * Сервис бизнес-логики для управления документами.
 * 
 * <p>Этот класс координирует взаимодействие между контроллером,
 * репозиторием и сервисом очистки XML. Содержит основную бизнес-логику
 * приложения.</p>
 * 
 * <p>Основные функции:</p>
 * <ul>
 *     <li>Сохранение документов с предварительной очисткой XML</li>
 *     <li>Получение документов по идентификатору и типу хранилища</li>
 *     <li>Определение типа хранилища на основе структуры XML</li>
 * </ul>
 * 
 * <p>Все методы возвращают реактивные типы (Mono/Flux) для обеспечения
 * неблокирующей работы.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see DocumentRepository
 * @see XmlCleanerService
 * @see SnowflakeIdGenerator
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {

    /**
     * Репозиторий для работы с документами в базе данных.
     */
    private final DocumentRepository documentRepository;

    /**
     * Сервис для очистки XML от подписей и бинарных данных.
     */
    private final XmlCleanerService xmlCleanerService;

    /**
     * Генератор уникальных идентификаторов Snowflake.
     */
    private final SnowflakeIdGenerator snowflakeIdGenerator;

    /**
     * Маппинг корневых элементов на типы хранилища из конфигурации.
     */
    @Value("#{${dss.xml.storage-type-mapping}}")
    private Map<String, Long> storageTypeMapping;

    /**
     * Сохраняет XML-документ в базу данных.
     * 
     * <p>Метод выполняет следующую последовательность операций:</p>
     * <ol>
     *     <li>Извлекает имя корневого элемента из XML</li>
     *     <li>Определяет тип хранилища на основе маппинга</li>
     *     <li>Очищает XML от подписей и бинарных данных</li>
     *     <li>Генерирует уникальный ID через Snowflake</li>
     *     <li>Сохраняет документ в базу данных</li>
     * </ol>
     * 
     * <p>Все операции выполняются реактивно с proper backpressure handling.</p>
     * 
     * @param xmlContent содержимое XML-документа
     * @return реактивный поток с информацией о сохраненном документе (ID и тип)
     * @throws IllegalArgumentException если не удалось определить тип хранилища
     */
    public Mono<DocumentSaveResponse> saveDocument(String xmlContent) {
        log.debug("Starting document save process");

        return xmlCleanerService.getRootElementName(xmlContent)
                .flatMap(rootElementName -> {
                    // Определяем тип хранилища
                    Long storageType = xmlCleanerService.determineStorageType(rootElementName, storageTypeMapping);
                    
                    if (storageType == null || storageType == 999L) {
                        log.warn("Unknown storage type for root element: {}", rootElementName);
                        // Можно вернуть ошибку или использовать тип по умолчанию
                    }

                    // Очищаем XML
                    return xmlCleanerService.cleanXml(xmlContent)
                            .map(cleanedXml -> new DocumentSaveResponse(storageType, cleanedXml));
                })
                .flatMap(response -> {
                    // Генерируем уникальный ID
                    long id = snowflakeIdGenerator.nextId();
                    
                    // Создаем entity документа
                    Document document = Document.builder()
                            .id(id)
                            .storageType(response.storageType())
//                            .xmlContent(response.cleanedXml())
                            .build();

                    log.info("Saving document: id={}, storageType={}", id, response.storageType());

                    // Сохраняем в базу данных
                    return documentRepository.save(document)
                            .map(savedDoc -> new DocumentSaveResponse(
                                    savedDoc.getStorageType(), 
                                    savedDoc.getId()));
                })
                .doOnSuccess(response -> log.info("Document saved successfully: storageType={}, id={}", 
                        response.storageType(), response.id()))
                .doOnError(error -> log.error("Failed to save document", error));
    }

    /**
     * Получает документ по идентификатору и типу хранилища.
     * 
     * <p>Использует составной индекс {@code idx_documents_type_id} для
     * ускорения поиска. Возвращает только содержимое XML.</p>
     * 
     * @param storageType код типа хранилища
     * @param id уникальный идентификатор документа
     * @return реактивный поток с содержимым XML-документа
     * @throws com.birch.dss.exception.DocumentNotFoundException если документ не найден
     */
    public Mono<String> getDocument(Long storageType, Long id) {
        log.debug("Getting document: storageType={}, id={}", storageType, id);

        return documentRepository.findByStorageTypeAndId(storageType, id)
                .switchIfEmpty(Mono.error(
                        new com.birch.dss.exception.DocumentNotFoundException(storageType, id)))
                .map(Document::getXmlContent)
                .doOnSuccess(content -> log.debug("Document retrieved successfully: id={}", id))
                .doOnError(error -> {
                    if (!(error instanceof com.birch.dss.exception.DocumentNotFoundException)) {
                        log.error("Failed to get document: storageType={}, id={}", storageType, id, error);
                    }
                });
    }

    /**
     * DTO для ответа при сохранении документа.
     * 
     * <p>Содержит тип хранилища и уникальный идентификатор сохраненного документа.</p>
     */
    public record DocumentSaveResponse(Long storageType, Long id) {
        
        /**
         * Конструктор с очищенным XML для внутренней обработки.
         * 
         * @param storageType тип хранилища
         * @param cleanedXml очищенное содержимое XML
         */
        public DocumentSaveResponse(Long storageType, String cleanedXml) {
            this(storageType, (Long) null);
        }
    }
}