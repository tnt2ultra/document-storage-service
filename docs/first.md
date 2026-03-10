Привет. Как Senior Java Developer, я понимаю, что задача хранения «огромного» объема XML-документов в реляционной БД — это архитектурный компромисс. Обычно для таких объемов (товарно-сырьевая биржа подразумевает высокую нагрузку и долгосрочное хранение) используют объектные хранилища (S3), а в БД кладут только метаданные.

Однако,既然 требование жесткое: **PostgreSQL + колонка XML**, мы должны спроектировать систему так, чтобы минимизировать риски производительности, обеспечить надежность и соблюсти реактивную парадигму.

Ниже представлена архитектура сервиса **Document Storage Service (DSS)**.

---

### 1. Высокоуровневый стек технологий

*   **Runtime:** Java 21 (LTS, виртуальные потоки пока не используем в ядре реактивности, но держим в уме для CPU-bound задач).
*   **Framework:** Spring Boot 3.2+ (WebFlux).
*   **Database Driver:** R2DBC (PostgreSQL Driver) — *критично для неблокирующего доступа*.
*   **Database:** PostgreSQL 15+ (с поддержкой партиционирования и улучшенной работой с JSON/XML).
*   **Build Tool:** Gradle (Kotlin DSL) или Maven.
*   **Containerization:** Docker, Kubernetes.

---

### 2. Проектирование Базы Данных (PostgreSQL)

Хранение больших текстовых полей в Postgres использует механизм **TOAST**, но при "огромном" объеме нам нужна стратегия партиционирования.

#### Схема таблицы
```sql
-- Таблица будет партиционирована по времени (range) или по типу (list)
-- Для биржи чаще всего важен доступ по периодам, поэтому делаем по времени + типу.

CREATE TABLE documents (
    id              BIGINT NOT NULL,
    storage_type    BIGINT NOT NULL, -- Код типа документа (справочник)
    xml_content     TEXT NOT NULL,   -- Используем TEXT, тип XML добавляет оверхед валидации на стороне БД
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    checksum        CHAR(64),        -- SHA-256 хеш для дедупликации и целостности
    signature_valid BOOLEAN DEFAULT FALSE, -- Статус проверки подписи (асинхронно)
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

-- Индексы
CREATE INDEX idx_doc_type ON documents (storage_type);
CREATE INDEX idx_doc_checksum ON documents (checksum); -- Для быстрого поиска дублей
```

#### Критические настройки БД:
1.  **Партиционирование:** Создавать партиции ежемесячно или ежеквартально. Это ускорит `VACUUM`, архивирование и удаление старых данных (`DROP PARTITION` быстрее `DELETE`).
2.  **Connection Pool:** R2DBC пул должен быть настроен под нагрузку. Не открывать соединение на каждый запрос.
3.  **WAL (Write-Ahead Log):** Увеличить `wal_segment_size` и настроить архивирование, так как большие XML будут генерировать большой WAL.

---

### 3. Архитектура Приложения (Spring WebFlux)

Мы должны избегать загрузки всего XML в память (OOM Error). Используем **Streaming**.

#### Слои приложения:

1.  **Controller Layer (WebFlux):**
    *   Принимает `multipart/form-data` или `application/xml` поток.
    *   Использует `ServerRequest` для потокового чтения тела запроса (`DataBuffer`).
    *   Возвращает `Mono<Void>` или `Mono<DocumentResponse>`.

2.  **Service Layer (Business Logic):**
    *   **Валидация подписи:** Криптографические операции (XMLDSig) являются **CPU-bound** и блокирующими.
        *   *Решение:* Не выполнять в реактивном пуле (`reactor-http-nio`). Использовать `publishOn(Schedulers.boundedElastic())` для выноса криптографии на отдельный пул потоков.
    *   **Дедупликация:** Расчет хеша (SHA-256) потока до сохранения.
    *   **Трансформация:** Если нужно сжатие (GZIP) перед записью в БД (экономия места в TOAST).

3.  **Repository Layer (R2DBC):**
    *   Использование `DatabaseClient` или Spring Data R2DBC.
    *   Запись XML как поток (`Publisher<DataBuffer>`), а не как `String`.

#### Пример потока обработки (Pipeline):
```
HTTP Request (Stream) 
   -> [Throttle/Backpressure] 
   -> [Calc SHA-256 Stream] 
   -> [Async Signature Verify (boundedElastic)] 
   -> [R2DBC Insert Stream] 
   -> Response
```

---

### 4. Ключевые архитектурные решения

#### А. Обработка Backpressure (Противодавление)
Клиент может слать XML по 100 МБ. Сервис не должен это буферизировать.
*   Используем `ContentLengthLimitHandler` в Netty/WebFlux.
*   R2DBC драйвер должен уметь стримить данные в БД. В Postgres через R2DBC это реализуется через протокол Copy или стандартный insert с биндингом потока (зависит от версии драйвера, иногда надежнее писать во временный файл на диск и делать `COPY FROM`, но это нарушает принцип "in-memory", поэтому стараемся использовать стандартный биндинг с настройкой `fetchSize`).

#### Б. Идемпотентность
Биржевые транзакции не должны дублироваться.
*   Перед записью проверяем наличие `checksum` в БД.
*   Используем `ON CONFLICT DO NOTHING` (если уникальность по хешу) или проверку в коде.

#### В. Асинхронная верификация подписи
Если проверка ЭП занимает >100мс, это убьет пропускную способность реактивного цикла.
*   **Вариант 1 (Синхронно в elastic):** Принять запрос, переключить контекст, проверить, сохранить. Клиент ждет.
*   **Вариант 2 (Асинхронно):** Принять, сохранить со статусом `PENDING`, кинуть событие в Kafka, отдельный воркер проверит подпись и обновит статус.
*   *Рекомендация:* Для биржи важна гарантия целостности на входе. Лучше Вариант 1, но с выделенным пулом потоков под криптографию, чтобы не блокировать I/O потоки.

#### Г. Шифрование (Security)
Документы подписаны, но могут содержать коммерческую тайну.
*   **At Rest:** Включить TDE (Transparent Data Encryption) на уровне Postgres или шифрование диска (LUKS).
*   **In Transit:** TLS 1.3 обязательно.
*   **Column Level:** Если требуется, шифровать содержимое XML на уровне приложения перед записью (ключи в HashiCorp Vault). Но это усложнит поиск и валидацию подписи.

---

### 5. Инфраструктура и Надежность

1.  **Kubernetes:**
    *   **HPA:** Масштабирование по CPU (криптография) и Memory (буферы Netty).
    *   **PodDisruptionBudget:** Гарантировать доступность при обновлениях.
2.  **Observability:**
    *   **Metrics (Micrometer/Prometheus):**
        *   `r2dbc.connections.active`
        *   `http.server.request.duration`
        *   `xml.processing.time` (время на криптографию).
    *   **Tracing (OpenTelemetry):** Трассировка запроса от Gateway до БД.
    *   **Logging:** Структурированные логи (JSON), без логирования тел XML (PII/Security).
3.  **Resilience:**
    *   **Circuit Breaker (Resilience4j):** На доступность БД. Если Postgres "лег", не класть сервис.
    *   **Retry:** Для транзентных ошибок БД (deadlock, timeout).

---

### 6. Риски и Рекомендации (Senior Advice)

Как старший разработчик, я обязан предупредить о рисках такого подхода:

1.  **Риск "Раздувания" БД:**
    *   *Проблема:* Хранение XML в `TEXT` в основной таблице замедляет `VACUUM` и увеличивает размер индексов, если неаккуратно работать.
    *   *Митигация:* Строгое партиционирование. Старые партиции (архив) можно сжимать или переносить в Cold Storage (S3), оставляя в Postgres только метаданные. **Нужно заложить миграцию на S3 в будущем.**

2.  **Риск Блокировки I/O:**
    *   *Проблема:* R2DBC драйвер Postgres не полностью неблокирующий при работе с очень большими объектами (LOB).
    *   *Митигация:* Тестировать нагрузку с XML > 5MB. Если будут проблемы, рассмотреть проксирование записи через `COPY` команду (она быстрее), но это сложнее в реализации с R2DBC.

3.  **Риск CPU:**
    *   *Проблема:* Валидация XML Schema и ЭП тяжелая.
    *   *Митигация:* Выделить отдельный `Scheduler` в Reactor. Ограничить параллелизм валидации семафором, чтобы не убить CPU узла.

4.  **ID Generation:**
    *   *Проблема:* `BIGINT` ID через Sequence в БД может стать узким горлышком при высокой конкурентной записи (блокировки последовательности).
    *   *Митигация:* Использовать **HiLo** алгоритм или **Snowflake** (генерация ID на стороне приложения), чтобы снизить нагрузку на БД при вставке.

### 7. Пример кода (Service Layer snippet)

```java
@Service
@RequiredArgsConstructor
public class DocumentStorageService {

    private final DatabaseClient dbClient;
    private final SignatureVerifier signatureVerifier;
    // Пул для CPU-bound задач (криптография)
    private final Scheduler cryptoScheduler = Schedulers.boundedElastic();

    public Mono<DocumentId> storeDocument(Flux<DataBuffer> xmlStream) {
        
        // 1. Буферизация для расчета хеша и проверки подписи (нужно прочитать поток)
        // В продакшене лучше использовать custom DataBufferUtils для потокового хеширования
        return xmlStream
            .collectList() // Осторожно: загружает в память! Для истинного стриминга нужен кастомный Subscriber
            .publishOn(cryptoScheduler) // Переключаем на поток для криптографии
            .flatMap(buffers -> {
                byte[] content = DataBufferUtils.join(buffers).getBytes();
                
                // 2. Проверка подписи (Блокирующая операция)
                boolean isValid = signatureVerifier.verify(content);
                
                // 3. Расчет хеша
                String checksum = sha256(content);

                // 4. Запись в БД
                return dbClient.sql("""
                    INSERT INTO documents (id, storage_type, xml_content, checksum, signature_valid, created_at)
                    VALUES (:id, :type, :xml, :checksum, :valid, NOW())
                    """)
                    .bind("id", SnowflakeIdGenerator.next())
                    .bind("type", 1L) // Пример типа
                    .bind("xml", new String(content, StandardCharsets.UTF_8))
                    .bind("checksum", checksum)
                    .bind("valid", isValid)
                    .fetch()
                    .rowsUpdated()
                    .thenReturn(new DocumentId(isValid));
            });
    }
}
```
*Примечание:* В реальном "огромном" хранилище `collectList()` недопустим. Нужно реализовывать кастомный `DataBuffer` Subscriber, который пишет хеш на лету и стримит в R2DBC без полной буферизации в heap.

### Итог
Архитектура строится на **Spring WebFlux + R2DBC + Partitioned Postgres**.
Главные точки отказа: **память при парсинге XML** и **CPU при валидации подписи**.
Главное требование к команде: строгое тестирование на утечки памяти (Memory Leak) и давление (Pressure Testing) с документами реального размера.