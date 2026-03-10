package com.birch.dss.exception;

import lombok.Getter;

/**
 * Исключение, выбрасываемое при отсутствии документа в базе данных.
 * 
 * <p>Используется когда запрос на получение документа по ID и типу
 * хранилища не возвращает результатов.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 */
@Getter
public class DocumentNotFoundException extends RuntimeException {

    /**
     * Код типа хранилища запрошенного документа.
     */
    private final Long storageType;

    /**
     * Уникальный идентификатор запрошенного документа.
     */
    private final Long id;

    /**
     * Создает новое исключение с информацией о запрошенном документе.
     * 
     * @param storageType код типа хранилища
     * @param id уникальный идентификатор документа
     */
    public DocumentNotFoundException(Long storageType, Long id) {
        super(String.format("Document not found: storageType=%d, id=%d", storageType, id));
        this.storageType = storageType;
        this.id = id;
    }
}