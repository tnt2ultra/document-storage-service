package com.birch.dss.config;

import com.birch.dss.util.SnowflakeIdGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурационный класс для генератора ID Snowflake.
 * 
 * <p>Этот класс создает бин {@link SnowflakeIdGenerator} с параметрами
 * из конфигурации приложения. Параметры передаются через конструктор.</p>
 * 
 * <p>В production-среде рекомендуется передавать {@code workerId} через
 * переменную окружения для обеспечения уникальности между экземплярами сервиса.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see SnowflakeIdGenerator
 */
@Configuration
public class SnowflakeConfig {

    /**
     * Создает бин генератора ID Snowflake.
     * 
     * <p>Генератор является синглтоном и используется во всем приложении
     * для генерации уникальных идентификаторов документов.</p>
     * 
     * @param workerId ID воркера из конфигурации
     * @param datacenterId ID датацентра из конфигурации
     * @return настроенный генератор ID
     */
    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator(
            @org.springframework.beans.factory.annotation.Value("${dss.snowflake.worker-id:0}") long workerId,
            @org.springframework.beans.factory.annotation.Value("${dss.snowflake.datacenter-id:0}") long datacenterId) {
        return new SnowflakeIdGenerator(workerId, datacenterId);
    }
}