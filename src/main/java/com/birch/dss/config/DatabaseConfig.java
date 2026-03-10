package com.birch.dss.config;

import io.r2dbc.spi.ConnectionFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.r2dbc.config.EnableR2dbcAuditing;
import org.springframework.r2dbc.core.DatabaseClient;

/**
 * Конфигурация базы данных для реактивного доступа через R2DBC.
 * 
 * <p>Этот класс настраивает компоненты для работы с PostgreSQL через
 * реактивный драйвер R2DBC. Включает аудит для автоматического заполнения
 * временных меток.</p>
 * 
 * <p>Основные настройки пула соединений определяются в application.yml
 * в секции {@code spring.r2dbc.pool}.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see ConnectionFactory
 * @see DatabaseClient
 */
@Configuration
@EnableR2dbcAuditing
public class DatabaseConfig {

    /**
     * Создает бин DatabaseClient для выполнения SQL-запросов.
     * 
     * <p>DatabaseClient предоставляет программный API для выполнения
     * запросов к базе данных. Используется когда стандартных методов
     * Repository недостаточно.</p>
     * 
     * @param connectionFactory фабрика соединений R2DBC
     * @return настроенный DatabaseClient
     */
    @Bean
    public DatabaseClient databaseClient(ConnectionFactory connectionFactory) {
        return DatabaseClient.create(connectionFactory);
    }
}