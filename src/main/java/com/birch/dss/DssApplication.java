package com.birch.dss;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;

/**
 * Точка входа в приложение Document Storage Service (DSS).
 * 
 * <p>Это реактивный микросервис для хранения XML-документов товарно-сырьевой биржи.
 * Приложение построено на основе Spring WebFlux и использует неблокирующий I/O
 * для всех операций ввода-вывода (HTTP, база данных).</p>
 * 
 * <p>Основные характеристики:</p>
 * <ul>
 *     <li>Реактивная архитектура на основе Project Reactor</li>
 *     <li>Хранение документов в PostgreSQL через R2DBC</li>
 *     <li>Генерация уникальных ID через алгоритм Snowflake</li>
 *     <li>Очистка XML от подписей и бинарных данных перед сохранением</li>
 * </ul>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @since 2024
 */
@SpringBootApplication
public class DssApplication {

    /**
     * Основной метод запуска приложения Spring Boot.
     * 
     * <p>Этот метод инициализирует контекст приложения и запускает 
     * встроенный веб-сервер (Netty для WebFlux).</p>
     * 
     * @param args аргументы командной строки
     */
    public static void main(String[] args) {
        SpringApplication.run(DssApplication.class, args);
    }

    /**
     * Стратегия миграции Flyway для очистки базы данных перед применением миграций.
     * 
     * <p>В development-среде полезно очищать базу данных при каждом запуске,
     * чтобы обеспечить чистое состояние для тестирования. В production
     * эта стратегия должна быть отключена.</p>
     * 
     * @return стратегия миграции Flyway
     */
    @Bean
    FlywayMigrationStrategy flywayMigrationStrategy() {
        return flyway -> {
            // Очищаем базу данных перед миграцией (только для dev/test)
            // В production использовать с осторожностью
            flyway.clean();
            flyway.migrate();
        };
    }
}