package com.birch.dss.repository;

import com.birch.dss.domain.Document;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

/**
 * Реактивный репозиторий для работы с документами в базе данных.
 * 
 * <p>Интерфейс расширяет {@link ReactiveCrudRepository}, что предоставляет
 * стандартные CRUD-операции в реактивном стиле (возвращают Mono/Flux).</p>
 * 
 * <p>Все методы выполняют неблокирующие запросы к PostgreSQL через R2DBC.
 * Это означает, что потоки выполнения не блокируются во время ожидания
 * ответа от базы данных.</p>
 * 
 * <p>Дополнительные методы поиска определяются через именование методов
 * (query derivation) или аннотацию {@code @Query}.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @param <Document> тип сущности
 * @see ReactiveCrudRepository
 * @see org.springframework.data.r2dbc.repository.Query
 */
@Repository
public interface DocumentRepository extends ReactiveCrudRepository<Document, Long> {

    /**
     * Поиск документа по идентификатору и типу хранилища.
     * 
     * <p>Используется составной индекс {@code idx_documents_type_id} для
     * ускорения поиска. Возвращает {@link Mono} с найденным документом
     * или пустым Mono, если документ не найден.</p>
     * 
     * @param storageType код типа хранилища
     * @param id уникальный идентификатор документа
     * @return реактивный поток с найденным документом (или пустой)
     */
    Mono<Document> findByStorageTypeAndId(Long storageType, Long id);

    /**
     * Проверка существования документа по идентификатору.
     * 
     * <p>Используется для быстрой проверки наличия документа без загрузки
     * всего содержимого. Возвращает {@link Mono<Boolean>}.</p>
     * 
     * @param id уникальный идентификатор документа
     * @return реактивный поток с флагом существования
     */
    Mono<Boolean> existsById(Long id);
}