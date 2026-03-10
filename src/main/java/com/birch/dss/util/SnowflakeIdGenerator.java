package com.birch.dss.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.NetworkInterface;

/**
 * Генератор уникальных идентификаторов на основе алгоритма Snowflake.
 * 
 * <p>Алгоритм Snowflake генерирует 64-битные уникальные ID, состоящие из:</p>
 * <ul>
 *     <li>1 бит - знак (всегда 0)</li>
 *     <li>41 бит - временная метка (миллисекунды с кастомной эпохи)</li>
 *     <li>5 бит - ID датацентра</li>
 *     <li>5 бит - ID воркера (уникальный для каждого экземпляра сервиса)</li>
 *     <li>12 бит - последовательный номер (для уникальности в рамках миллисекунды)</li>
 * </ul>
 * 
 * <p>Преимущества перед SEQUENCE базы данных:</p>
 * <ul>
 *     <li>Децентрализованная генерация (не требует запроса к БД)</li>
 *     <li>Сортируемость по времени (ID увеличиваются со временем)</li>
 *     <li>Высокая производительность (до 10,000 ID/сек на воркер)</li>
 * </ul>
 * 
 * <p>Класс потокобезопасен и может использоваться в многопоточной среде.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see <a href="https://blog.twitter.com/engineering/en_us/a/2010/announcing-snowflake.html">Twitter Snowflake</a>
 */
@Slf4j
@Component
public class SnowflakeIdGenerator {

    /**
     * Начальная эпоха для временной метки (в миллисекундах).
     * 
     * <p>Используется кастомная эпоха для экономии битов временной метки.
     * Значение соответствует 2024-01-01 00:00:00 UTC.</p>
     */
    private static final long START_EPOCH = 1704067200000L;

    /**
     * Количество бит для каждой части ID.
     */
    private static final long TIMESTAMP_BITS = 41L;
    private static final long DATACENTER_BITS = 5L;
    private static final long WORKER_BITS = 5L;
    private static final long SEQUENCE_BITS = 12L;

    /**
     * Максимальные значения для каждой части ID.
     */
    private static final long MAX_DATACENTER_ID = ~(-1L << DATACENTER_BITS);
    private static final long MAX_WORKER_ID = ~(-1L << WORKER_BITS);
    private static final long MAX_SEQUENCE = ~(-1L << SEQUENCE_BITS);

    /**
     * Сдвиг битов для каждой части ID.
     */
    private static final long WORKER_SHIFT = SEQUENCE_BITS;
    private static final long DATACENTER_SHIFT = SEQUENCE_BITS + WORKER_BITS;
    private static final long TIMESTAMP_SHIFT = SEQUENCE_BITS + WORKER_BITS + DATACENTER_BITS;

    /**
     * ID датацентра (0-31).
     */
    private final long datacenterId;

    /**
     * ID воркера (0-31). Должен быть уникальным для каждого экземпляра сервиса.
     */
    private final long workerId;

    /**
     * Последовательный номер для уникальности в рамках одной миллисекунды.
     */
    private long sequence = 0L;

    /**
     * Последняя сгенерированная временная метка.
     */
    private long lastTimestamp = -1L;

    /**
     * Конструктор генератора ID.
     * 
     * <p>Инициализирует ID датацентра и воркера из конфигурации.
     * Выполняет валидацию значений (должны быть в допустимом диапазоне).</p>
     * 
     * @param workerId ID воркера из конфигурации (0-31)
     * @param datacenterId ID датацентра из конфигурации (0-31)
     * @throws IllegalArgumentException если ID выходят за допустимые пределы
     */
    public SnowflakeIdGenerator(
            @Value("${dss.snowflake.worker-id:0}") long workerId,
            @Value("${dss.snowflake.datacenter-id:0}") long datacenterId) {
        
        if (workerId > MAX_WORKER_ID || workerId < 0) {
            throw new IllegalArgumentException(
                String.format("Worker ID must be between 0 and %d", MAX_WORKER_ID));
        }
        
        if (datacenterId > MAX_DATACENTER_ID || datacenterId < 0) {
            throw new IllegalArgumentException(
                String.format("Datacenter ID must be between 0 and %d", MAX_DATACENTER_ID));
        }

        this.workerId = workerId;
        this.datacenterId = datacenterId;
        
        log.info("SnowflakeIdGenerator initialized: workerId={}, datacenterId={}", 
                 workerId, datacenterId);
    }

    /**
     * Генерирует следующий уникальный идентификатор.
     * 
     * <p>Метод синхронизирован для обеспечения потокобезопасности.
     * В высоконагруженных системах можно рассмотреть использование
     * AtomicLong для оптимизации.</p>
     * 
     * @return уникальный 64-битный идентификатор
     * @throws RuntimeException если часы вернулись назад
     */
    public synchronized long nextId() {
        long timestamp = System.currentTimeMillis();

        // Проверка на возврат часов назад
        if (timestamp < lastTimestamp) {
            log.error("Clock moved backwards! Refusing to generate ID for {} milliseconds", 
                      lastTimestamp - timestamp);
            throw new RuntimeException(
                String.format("Clock moved backwards. Refusing to generate ID for %d milliseconds", 
                              lastTimestamp - timestamp));
        }

        // Если та же миллисекунда - увеличиваем последовательный номер
        if (lastTimestamp == timestamp) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            // Переполнение последовательного номера
            if (sequence == 0) {
                // Ждем следующую миллисекунду
                timestamp = waitNextMillis(lastTimestamp);
            }
        } else {
            // Новая миллисекунда - сбрасываем последовательный номер
            sequence = 0L;
        }

        lastTimestamp = timestamp;

        // Комбинируем все части в один ID
        long id = ((timestamp - START_EPOCH) << TIMESTAMP_SHIFT)
                | (datacenterId << DATACENTER_SHIFT)
                | (workerId << WORKER_SHIFT)
                | sequence;

        log.debug("Generated ID: {} (timestamp={}, worker={}, seq={})", 
                  id, timestamp, workerId, sequence);
        
        return id;
    }

    /**
     * Ожидает следующую миллисекунду при переполнении последовательного номера.
     * 
     * @param lastTimestamp последняя сгенерированная временная метка
     * @return временная метка следующей миллисекунды
     */
    private long waitNextMillis(long lastTimestamp) {
        long timestamp = System.currentTimeMillis();
        while (timestamp <= lastTimestamp) {
            timestamp = System.currentTimeMillis();
            // Небольшая пауза для снижения CPU нагрузки
            Thread.yield();
        }
        return timestamp;
    }

    /**
     * Получает текущий ID воркера.
     * 
     * @return ID воркера
     */
    public long getWorkerId() {
        return workerId;
    }

    /**
     * Получает текущий ID датацентра.
     * 
     * @return ID датацентра
     */
    public long getDatacenterId() {
        return datacenterId;
    }
}