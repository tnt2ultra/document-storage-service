package com.birch.dss.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Юнит-тесты для генератора уникальных идентификаторов Snowflake.
 * 
 * <p>Тестирует основные свойства генератора ID:</p>
 * <ul>
 *     <li>Уникальность генерируемых ID</li>
 *     <li>Потокобезопасность (конкурентная генерация)</li>
 *     <li>Сортируемость по времени (ID увеличиваются со временем)</li>
 *     <li>Валидация параметров (workerId, datacenterId)</li>
 * </ul>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see SnowflakeIdGenerator
 */
class SnowflakeIdGeneratorTest {

    private SnowflakeIdGenerator idGenerator;

    @BeforeEach
    void setUp() {
        // Создаем генератор с валидными параметрами
        idGenerator = new SnowflakeIdGenerator(1L, 0L);
    }

    @Test
    @DisplayName("Генератор должен создавать уникальные ID")
    void nextId_shouldGenerateUniqueIds() {
        // Given
        Set<Long> ids = new HashSet<>();
        int count = 10000;

        // When
        for (int i = 0; i < count; i++) {
            ids.add(idGenerator.nextId());
        }

        // Then
        assertThat(ids).hasSize(count);
    }

    @Test
    @DisplayName("Генератор должен быть потокобезопасным")
    void nextId_shouldBeThreadSafe() throws InterruptedException {
        // Given
        int threadCount = 10;
        int idsPerThread = 1000;
        Set<Long> allIds = new HashSet<>();
        CountDownLatch latch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        // When
        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    for (int j = 0; j < idsPerThread; j++) {
                        synchronized (allIds) {
                            allIds.add(idGenerator.nextId());
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Then
        assertThat(allIds).hasSize(threadCount * idsPerThread);
    }

    @Test
    @DisplayName("ID должны быть сортируемыми по времени")
    void nextId_shouldGenerateTimeOrderedIds() {
        // Given
        long firstId = idGenerator.nextId();
        
        // Небольшая пауза для изменения временной метки
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // When
        long secondId = idGenerator.nextId();

        // Then
        assertThat(secondId).isGreaterThan(firstId);
    }

    @Test
    @DisplayName("Генератор должен отклонять невалидный workerId")
    void constructor_shouldRejectInvalidWorkerId() {
        // Then
        assertThatThrownBy(() -> new SnowflakeIdGenerator(32L, 0L))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Worker ID must be between 0 and 31");
    }

    @Test
    @DisplayName("Генератор должен отклонять невалидный datacenterId")
    void constructor_shouldRejectInvalidDatacenterId() {
        // Then
        assertThatThrownBy(() -> new SnowflakeIdGenerator(0L, 32L))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Datacenter ID must be between 0 and 31");
    }

    @Test
    @DisplayName("Генератор должен сохранять параметры workerId и datacenterId")
    void constructor_shouldStoreParameters() {
        // Given
        long workerId = 5L;
        long datacenterId = 3L;

        // When
        SnowflakeIdGenerator generator = new SnowflakeIdGenerator(workerId, datacenterId);

        // Then
        assertThat(generator.getWorkerId()).isEqualTo(workerId);
        assertThat(generator.getDatacenterId()).isEqualTo(datacenterId);
    }

    @Test
    @DisplayName("Генератор должен создавать положительные ID")
    void nextId_shouldGeneratePositiveIds() {
        // When
        long id = idGenerator.nextId();

        // Then
        assertThat(id).isPositive();
    }
}