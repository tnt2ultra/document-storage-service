package com.birch.dss.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;

/**
 * Entity-класс для представления документа в базе данных.
 * 
 * <p>Этот класс映射ит таблицу {@code documents} в PostgreSQL и используется
 * для реактивной работы с данными через Spring Data R2DBC.</p>
 * 
 * <p>Основные поля:</p>
 * <ul>
 *     <li>{@code id} - уникальный идентификатор документа (Snowflake)</li>
 *     <li>{@code storageType} - код типа хранилища (определяется по структуре XML)</li>
 *     <li>{@code xmlContent} - очищенное содержимое XML-документа</li>
 *     <li>{@code createdAt} - временная метка создания записи</li>
 * </ul>
 * 
 * <p>Класс использует Lombok для генерации шаблонного кода (геттеры, сеттеры,
 * конструкторы, builder). Аннотации Spring Data указывают на маппинг полей
 * к колонкам таблицы.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see org.springframework.data.annotation.Id
 * @see org.springframework.data.relational.core.mapping.Table
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("documents")
public class Document {

    /**
     * Уникальный идентификатор документа.
     * 
     * <p>Генерируется на стороне сервиса с использованием алгоритма Snowflake.
     * Не используется AUTO_INCREMENT или SEQUENCE базы данных для обеспечения
     * децентрализованной генерации ID.</p>
     */
    @Id
    private Long id;

    /**
     * Код типа хранилища.
     * 
     * <p>Определяется на основе анализа структуры XML (имя корневого элемента
     * или пространство имен). Маппинг настраивается в {@code application.yml}.</p>
     * 
     * <p>Примеры значений:</p>
     * <ul>
     *     <li>101 - Contract (договор)</li>
     *     <li>102 - Agreement (соглашение)</li>
     *     <li>103 - Invoice (счет)</li>
     *     <li>104 - Report (отчет)</li>
     *     <li>999 - Default (неопознанный тип)</li>
     * </ul>
     */
    @Column("storage_type")
    private Long storageType;

    /**
     * Содержимое XML-документа после очистки.
     * 
     * <p>Перед сохранением из XML удаляются:</p>
     * <ul>
     *     <li>Элементы цифровых подписей (ds:Signature)</li>
     *     <li>Элементы с бинарными данными в формате Base64</li>
     * </ul>
     * 
     * <p>Используется тип TEXT вместо XML для снижения оверхеда валидации
     * на стороне базы данных.</p>
     */
    @Column("xml_content")
    private String xmlContent;

    /**
     * Временная метка создания записи.
     * 
     * <p>Устанавливается автоматически базой данных при вставке записи
     * (DEFAULT NOW() в схеме таблицы).</p>
     */
    @Column("created_at")
    private Instant createdAt;
}