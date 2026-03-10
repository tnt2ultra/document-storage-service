# Техническое Задание (ТЗ) на разработку сервиса Document Storage Service (DSS)

**Версия:** 1.0  
**Статус:** Утверждено  
**Дата:** 24.05.2024  
**Роль:** Senior Java Developer  

---

## 1. Введение и Цель
Разработать неблокирующий реактивный микросервис **Document Storage Service (DSS)** для хранения и retrieval очищенных XML-документов товарно-сырьевой биржи. Сервис обеспечивает прием XML, его предварительную обработку (удаление подписей и бинарных данных), сохранение в PostgreSQL и выдачу по запросу.

**Ключевые ограничения:**
*   Архитектура: Reactive (Non-blocking I/O).
*   Валидация криптографических подписей **не требуется** (подписи удаляются).
*   Шифрование данных **не требуется** (v1).
*   Партиционирование БД **не требуется** (v1).

---

## 2. Технологический Стек

| Компонент | Технология | Версия / Примечание |
| :--- | :--- | :--- |
| **Язык** | Java | **25** (использовать latest EA или релиз на момент старта) |
| **Сборка** | Maven | Latest stable |
| **Framework** | Spring Boot | 3.3+ (WebFlux) |
| **DB Driver** | R2DBC | PostgreSQL Driver (reactive) |
| **Database** | PostgreSQL | 15+ |
| **ID Generator** | Snowflake / HiLo | Реализация на стороне сервиса |
| **Container** | Docker | Alpine based |
| **Logging** | SLF4J + Logback | Structured JSON logs |

---

## 3. Архитектура Приложения

### 3.1. Принципы
1.  **Reactive First:** Весь I/O (HTTP, DB) должен быть неблокирующим. Использовать `Spring WebFlux` и `Spring Data R2DBC`.
2.  **CPU Offloading:** Операции парсинга и модификации XML являются CPU-bound и блокирующими. Они должны выполняться на отдельном пуле потоков (`Schedulers.boundedElastic()`), чтобы не блокировать Event Loop Netty.
3.  **Stateless:** Сервис не хранит состояние между запросами. ID генерируются локально.

### 3.2. Схема Базы Данных (PostgreSQL)
Таблица `documents`. Партиционирование отключено.

```sql
CREATE TABLE documents (
    id              BIGINT NOT NULL PRIMARY KEY,
    storage_type    BIGINT NOT NULL,
    xml_content     TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Индексы для ускорения поиска
CREATE INDEX idx_documents_type_id ON documents (storage_type, id);
CREATE INDEX idx_documents_created ON documents (created_at);
```

*Примечание:* Тип колонки `xml_content` — `TEXT`. Использование типа `XML` не требуется, так как валидация схемы не производится, а `TEXT` имеет меньший оверхед при записи больших объемов.

### 3.3. Генерация Идентификаторов (ID)
Использовать алгоритм **Snowflake** или **HiLo**.
*   **Предпочтение:** Snowflake (децентрализованная генерация).
*   **Конфигурация:** `Worker ID` должен передаваться через переменную окружения (`WORKER_ID`).
*   **Гарантии:** Уникальность ID в рамках всей системы (64-bit long).
*   **Запрещено:** Использование `AUTO_INCREMENT` / `SEQUENCE` в PostgreSQL для генерации ID.

---

## 4. Спецификация API

Сервис должен expose следующие REST endpoints.

### 4.1. Сохранение документа
*   **URL:** `POST /api/v1/documents`
*   **Content-Type:** `application/xml` или `text/xml`
*   **Body:** Raw XML string (поток).
*   **Логика обработки:**
    1.  Считать XML поток.
    2.  **Очистка XML:**
        *   Удалить все узлы подписей (например, элементы `ds:Signature` или пространства имен `http://www.w3.org/2000/09/xmldsig#`).
        *   Удалить содержимое узлов, содержащих Base64 данные (список XPath-путей или имен элементов должен быть вынесен в конфигурацию, например `xml.cleanup.binary-elements`).
    3.  **Определение `storage_type`:**
        *   Сервис должен определить `storage_type` на основе анализа структуры XML (например, по имени корневого элемента или пространству имен).
        *   Маппинг `RootElement -> StorageType` должен быть конфигурируемым (application.yml).
        *   Если тип не определен, вернуть ошибку `400 Bad Request`.
    4.  Сгенерировать `id` (Snowflake).
    5.  Сохранить в БД (очищенный XML, id, storage_type).
*   **Response (201 Created):**
    ```json
    {
      "storageType": 101,
      "id": 58392019283740192
    }
    ```
*   **Ошибки:**
    *   `400 Bad Request`: Неверный XML, не определен storage_type.
    *   `500 Internal Server Error`: Ошибка БД.

### 4.2. Получение документа
*   **URL:** `GET /api/v1/documents/{storageType}/{id}`
*   **Path Variables:**
    *   `storageType` (bigint)
    *   `id` (bigint)
*   **Response (200 OK):**
    *   **Content-Type:** `application/xml`
    *   **Body:** Очищенный XML контент (как был сохранен).
*   **Ошибки:**
    *   `404 Not Found`: Документ не найден.

---

## 5. Требования к Реализации (Implementation Details)

### 5.1. Обработка XML (XML Processing)
*   **Библиотека:** Использовать легковесный потоковый парсер (например, **StAX** или **Jackson XML**), совместимый с реактивным подходом. DOM-парсеры запрещены из-за высокого потребления памяти.
*   **Поток:** XML не должен полностью загружаться в память (`String`), если это возможно. Однако, учитывая необходимость удаления узлов, потребуется буферизация части документа.
*   **Безопасность:** Запретить обработку внешних сущностей (XXE Protection) при парсинге.
*   **Пул потоков:** Все операции парсинга и трансформации XML должны быть обернуты в `publishOn(Schedulers.boundedElastic())`.

### 5.2. Работа с БД (R2DBC)
*   Использовать `DatabaseClient` или `ReactiveCrudRepository`.
*   Настроить пул соединений (Connection Pool) в `application.yml`:
    *   `initialSize`: 10
    *   `maxSize`: 50 (настроить под нагрузку)
    *   `maxIdleTime`: 10m
*   Обработка транзентных ошибок БД: реализовать механизм Retry (max 3 attempts) для ошибок соединения.

### 5.3. Конфигурация (Configuration)
Все "магические" значения вынести в `application.yml`:
*   `dss.xml.cleanup.signatures`: список пространств имен подписей для удаления.
*   `dss.xml.cleanup.binary-elements`: список имен элементов, содержимое которых нужно обнулить/удалить.
*   `dss.xml.storage-type-mapping`: Map `<RootTagName, StorageTypeCode>`.
*   `dss.snowflake.worker-id`: ID воркера для генерации ID.

### 5.4. Логирование и Мониторинг
*   **Логи:** JSON формат.
*   **Запрет:** Категорически запрещено логировать содержимое XML (body запроса/ответа) в целях безопасности и производительности. Логировать только метаданные (ID, StorageType, Status, Duration).
*   **Metrics (Micrometer):**
    *   `dss.xml.processing.duration` (время на очистку XML).
    *   `dss.db.query.duration` (время запроса к БД).
    *   `http.server.requests` (стандартные метрики Spring).

---

## 6. Требования к Качеству и Тестированию

### 6.1. Unit Tests
*   Покрытие бизнес-логики (сервисный слой) > 80%.
*   Тесты на логику очистки XML (удаление подписей, удаление base64).
*   Тесты на генерацию ID (уникальность в рамках теста).

### 6.2. Integration Tests
*   Использовать **Testcontainers** для поднятия реального PostgreSQL.
*   Тесты контроллеров (`WebTestClient`) для проверки эндпоинтов.
*   Проверка сценариев: успешная запись, успешное чтение, запись невалидного XML, чтение несуществующего ID.

### 6.3. Нагрузочное тестирование (Local)
*   Перед релизом провести локальный прогон через JMeter/Wrk.
*   Цель: Убедиться в отсутствии утечек памяти (Memory Leak) при потоковой обработке больших XML (размером до 10MB).
*   Цель: Убедиться, что Event Loop не блокируется (monitoring Reactor thread usage).

---

## 7. План Разработки (Roadmap)

1.  **Настройка проекта:** Инициализация Maven, Java 25, зависимостей (WebFlux, R2DBC, Lombok, Testcontainers).
2.  **Инфраструктура:** Поднятие локального PostgreSQL через Docker Compose.
3.  **Ядро (Core):** Реализация генератора ID (Snowflake) и утилит очистки XML.
4.  **Слой данных:** Реализация Repository (R2DBC) и миграции БД (Flyway/Liquibase).
5.  **API:** Реализация Controller и Service слоев.
6.  **Тестирование:** Написание тестов, исправление багов.
7.  **Документация:** Swagger/OpenAPI спецификация (через `springdoc-openapi-webflux`).

---

## 8. Риски и Примечания для Разработчиков

1.  **Java 25:** На момент начала разработки версия может быть в статусе Early Access. Необходимо отслеживать стабильность используемых фич. Если критические баги — обсудить откат до Java 21 LTS.
2.  **Память:** При очистке XML избегайте создания лишних копий строк. Используйте `StringBuilder` или потоковую запись.
3.  **Backpressure:** Убедитесь, что HTTP сервер настроен на корректную обработку больших тел запросов (настройте `max-in-memory-size` в WebFlux, если требуется буферизация, но стремитесь к стримингу).
4.  **Storage Type:** Логика определения `storage_type` по XML является критической. Если структура XML изменится, сервис должен вернуть понятную ошибку, а не падать с NPE.

---

**Утверждаю:**  
CTO / Lead Architect  
_________________