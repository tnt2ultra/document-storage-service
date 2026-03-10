# Document Storage Service (DSS)

Реактивный микросервис для хранения XML-документов товарно-сырьевой биржи. 
Предназначен для приема, очистки и хранения подписанных XML-документов 
(договоры, соглашения, счета, отчеты) с последующим извлечением по запросу.

---

## 📋 Оглавление

- [О проекте](#о-проекте)
- [Архитектура](#архитектура)
- [Технологический стек](#технологический-стек)
- [Быстрый старт](#быстрый-старт)
- [Конфигурация](#конфигурация)
- [API Документация](#api-документация)
- [Разработка](#разработка)
- [Тестирование](#тестирование)
- [Мониторинг](#мониторинг)
- [Troubleshooting](#troubleshooting)
- [План развития](#план-развития)

---

## 📖 О проекте

**Document Storage Service** — это неблокирующий реактивный сервис, который:

1. **Принимает** XML-документы через REST API
2. **Очищает** документы от цифровых подписей и бинарных данных (Base64)
3. **Определяет** тип документа по структуре XML
4. **Генерирует** уникальный ID через алгоритм Snowflake
5. **Сохраняет** документы в PostgreSQL через R2DBC
6. **Возвращает** документы по запросу (storageType + id)

### Ключевые особенности

| Характеристика | Описание |
|---------------|----------|
| **Архитектура** | Реактивная (WebFlux + R2DBC) |
| **Производительность** | Неблокирующий I/O, потоковая обработка XML |
| **Масштабируемость** | Statelesss, горизонтальное масштабирование |
| **ID Генерация** | Snowflake (децентрализованная) |
| **Безопасность** | XXE Protection, ограничение размера запроса |

---

## 🏗 Архитектура

```
┌─────────────────┐     ┌──────────────────┐     ┌─────────────────┐
│   Client        │────▶│  DSS Controller  │────▶│  Document       │
│   (HTTP/XML)    │     │  (WebFlux)       │     │  Service        │
└─────────────────┘     └──────────────────┘     └────────┬────────┘
                                                          │
                                                          ▼
┌─────────────────┐     ┌──────────────────┐     ┌─────────────────┐
│   PostgreSQL    │◀────│  Document        │◀────│  XmlCleaner     │
│   (R2DBC)       │     │  Repository      │     │  Service (StAX) │
└─────────────────┘     └──────────────────┘     └─────────────────┘
```

### Поток обработки запроса (POST)

```
1. HTTP Request (XML) 
   └─▶ 2. Parse Root Element
       └─▶ 3. Determine Storage Type
           └─▶ 4. Clean XML (remove signatures, binary)
               └─▶ 5. Generate Snowflake ID
                   └─▶ 6. Save to PostgreSQL
                       └─▶ 7. Return {storageType, id}
```

---

## 🛠 Технологический стек

| Компонент | Технология | Версия |
|-----------|------------|--------|
| **Язык** | Java | 25 |
| **Фреймворк** | Spring Boot | 3.3.0 |
| **Web** | Spring WebFlux | 3.3.0 |
| **Database** | PostgreSQL | 15+ |
| **DB Driver** | R2DBC | 1.0.5.RELEASE |
| **Migration** | Flyway | 10.10.0 |
| **XML Processing** | StAX + Jackson XML | - |
| **Build** | Maven | 3.9+ |
| **Container** | Docker | 24+ |
| **Test** | JUnit 5 + Testcontainers | 5.10+ |

---

## 🚀 Быстрый старт

### Предварительные требования

- Java 25 (EA или релиз)
- Maven 3.9+
- Docker и Docker Compose
- PostgreSQL 15+ (или используйте docker-compose)

### 1. Клонирование репозитория

```bash
git clone https://github.com/birch/document-storage-service.git
cd document-storage-service
```

### 2. Запуск базы данных (Docker Compose)

```bash
# Запуск только PostgreSQL
docker-compose up -d postgres

# Запуск с мониторингом (Prometheus + Grafana)
docker-compose --profile monitoring up -d
```

### 3. Сборка проекта

```bash
# Компиляция с тестами
./mvnw clean verify

# Компиляция без тестов
./mvnw clean package -DskipTests
```

### 4. Запуск приложения

```bash
# Через Maven
./mvnw spring-boot:run

# Через JAR
java --enable-preview -jar target/document-storage-service-1.0.0-SNAPSHOT.jar

# С переменными окружения
WORKER_ID=1 java --enable-preview -jar target/document-storage-service-1.0.0-SNAPSHOT.jar
```

### 5. Проверка работоспособности

```bash
# Health check
curl http://localhost:8080/actuator/health

# Swagger UI
open http://localhost:8080/swagger-ui.html
```

---

## ⚙️ Конфигурация

### Основные параметры (application.yml)

| Параметр | Описание | По умолчанию |
|----------|----------|--------------|
| `server.port` | Порт HTTP-сервера | 8080 |
| `spring.r2dbc.url` | URL подключения к БД | r2dbc:postgresql://localhost:5432/dss_db |
| `spring.r2dbc.username` | Пользователь БД | dss_user |
| `spring.r2dbc.password` | Пароль БД | dss_password |
| `spring.r2dbc.pool.max-size` | Макс. размер пула соединений | 50 |
| `dss.snowflake.worker-id` | ID воркера для Snowflake | 0 |
| `dss.snowflake.datacenter-id` | ID датацентра | 0 |
| `spring.webflux.max-in-memory-size` | Макс. размер запроса | 10MB |

### Переменные окружения (Production)

```bash
# ID воркера (должен быть уникальным для каждого экземпляра)
export WORKER_ID=1

# Подключение к БД
export SPRING_R2DBC_URL=r2dbc:postgresql://prod-db:5432/dss_db
export SPRING_R2DBC_USERNAME=prod_user
export SPRING_R2DBC_PASSWORD=secure_password

# Профиль запуска
export SPRING_PROFILES_ACTIVE=prod
```

### Маппинг типов документов

В `application.yml` настроен маппинг корневых элементов XML на типы хранилища:

```yaml
dss:
  xml:
    storage-type-mapping:
      "Contract": 101    # Договоры
      "Agreement": 102   # Соглашения
      "Invoice": 103     # Счета
      "Report": 104      # Отчеты
      "Default": 999     # Неопознанные
```

---

## 📡 API Документация

### Base URL

```
http://localhost:8080/api/v1
```

### 1. Сохранение документа

**Запрос:**
```http
POST /api/v1/documents
Content-Type: application/xml

<?xml version="1.0" encoding="UTF-8"?>
<Contract>
    <Header>
        <Number>12345</Number>
    </Header>
</Contract>
```

**Ответ (201 Created):**
```json
{
  "storageType": 101,
  "id": 58392019283740192
}
```

**Коды ответов:**
| Код | Описание |
|-----|----------|
| 201 | Документ успешно сохранен |
| 400 | Некорректный XML или не определен тип |
| 500 | Внутренняя ошибка сервера |

### 2. Получение документа

**Запрос:**
```http
GET /api/v1/documents/{storageType}/{id}
Accept: application/xml
```

**Ответ (200 OK):**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<Contract>
    <Header>
        <Number>12345</Number>
    </Header>
</Contract>
```

**Коды ответов:**
| Код | Описание |
|-----|----------|
| 200 | Документ найден |
| 404 | Документ не найден |
| 500 | Внутренняя ошибка сервера |

### Swagger UI

Полная документация API доступна по адресу:
```
http://localhost:8080/swagger-ui.html
```

---

## 💻 Разработка

### Структура проекта

```
src/
├── main/
│   ├── java/com/birch/dss/
│   │   ├── controller/      # REST контроллеры
│   │   ├── service/         # Бизнес-логика
│   │   ├── repository/      # R2DBC репозитории
│   │   ├── domain/          # Entity классы
│   │   ├── config/          # Конфигурация
│   │   ├── util/            # Утилиты (Snowflake)
│   │   └── exception/       # Обработчики ошибок
│   └── resources/
│       ├── db/migration/    # Flyway миграции
│       └── application.yml  # Конфигурация
└── test/
    ├── java/                # Тесты
    └── resources/           # Тестовые данные
```

### Код-стайл

- Использовать **Reactive types** (Mono/Flux) для всех I/O операций
- CPU-bound операции выполнять на `Schedulers.boundedElastic()`
- Не логировать содержимое XML (безопасность)
- Покрывать тестами > 80% кода

### Сборка и запуск

```bash
# Локальная сборка
./mvnw clean install

# Запуск с отладкой
./mvnw spring-boot:run -Dspring-boot.run.jvmArguments="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=5005"

# Проверка качества кода
./mvnw checkstyle:check
./mvnw spotbugs:check
```

---

## 🧪 Тестирование

### Запуск тестов

```bash
# Все тесты
./mvnw test

# Только интеграционные тесты
./mvnw test -Dtest=DocumentControllerTest

# Только юнит-тесты
./mvnw test -Dtest=XmlCleanerServiceTest,SnowflakeIdGeneratorTest
```

### Покрытие кода

```bash
# Генерация отчета JaCoCo
./mvnw verify

# Открыть отчет
open target/site/jacoco/index.html
```

### Требования к покрытию

| Тип тестов | Мин. покрытие |
|------------|---------------|
| Unit Tests | 80% |
| Integration Tests | Критические пути |
| E2E Tests | Основные сценарии |

---

## 📊 Мониторинг

### Actuator Endpoints

| Endpoint | Описание | URL |
|----------|----------|-----|
| Health | Статус здоровья | `/actuator/health` |
| Info | Информация о приложении | `/actuator/info` |
| Metrics | Метрики приложения | `/actuator/metrics` |
| Prometheus | Формат Prometheus | `/actuator/prometheus` |

### Ключевые метрики

```
# Обработка запросов
http_server_requests_seconds_count
http_server_requests_seconds_sum

# Обработка XML
dss_xml_processing_duration_seconds

# База данных
r2dbc_connections_active
r2dbc_connections_idle
```

### Grafana Dashboard

При запуске с профилем `monitoring`:
```
http://localhost:3000 (admin/admin)
```

---

## 🔧 Troubleshooting

### Частые проблемы

#### 1. Ошибка подключения к БД

```
ERROR: Connection refused
```

**Решение:**
```bash
# Проверить статус контейнера
docker-compose ps

# Проверить логи PostgreSQL
docker-compose logs postgres

# Убедиться что порт 5432 свободен
lsof -i :5432
```

#### 2. Ошибка генерации ID (Clock moved backwards)

```
RuntimeException: Clock moved backwards
```

**Решение:**
- Проверить синхронизацию времени на сервере
- Перезапустить приложение
- В production использовать NTP

#### 3. OOM Error при обработке больших XML

```
java.lang.OutOfMemoryError: Java heap space
```

**Решение:**
```bash
# Увеличить heap
export JAVA_OPTS="-Xmx512m -Xms256m"

# Проверить max-in-memory-size в application.yml
spring.webflux.max-in-memory-size: 10MB
```

#### 4. Тесты не запускаются (Testcontainers)

```
Could not find a valid Docker environment
```

**Решение:**
```bash
# Проверить Docker
docker ps

# Проверить права пользователя
sudo usermod -aG docker $USER

# Перелогиниться и повторить
```

### Логирование

Уровень логирования можно изменить runtime:

```bash
# Включить DEBUG логи
curl -X POST http://localhost:8080/actuator/loggers/com.birch.dss \
  -H 'Content-Type: application/json' \
  -d '{"configuredLevel":"DEBUG"}'
```

---

## 📈 План развития

### Версия 1.0 (Текущая)
- [x] Базовый CRUD API
- [x] Очистка XML от подписей
- [x] Snowflake ID генерация
- [x] R2DBC + PostgreSQL
- [x] Интеграционные тесты

### Версия 1.1 (Планируется)
- [ ] Партиционирование таблицы по времени
- [ ] Кэширование часто запрашиваемых документов (Redis)
- [ ] Пагинация для списков документов
- [ ] Асинхронная загрузка больших файлов

### Версия 2.0 (Roadmap)
- [ ] Миграция больших XML в S3 (в БД только метаданные)
- [ ] Шифрование данных на уровне приложения
- [ ] Аудит изменений документов
- [ ] GraphQL API для сложных запросов

---

## 📄 Лицензия

Proprietary. Все права защищены.

---

## 👥 Контакты

- **Технический лидер:** Senior Java Developer
- **Команда:** Backend Team @ Birch Exchange
- **Документация:** https://confluence.birch.internal/dss

---

## 🙏 Благодарности

Спасибо всем участникам разработки:
- Backend Team за реализацию реактивной архитектуры
- DBA Team за оптимизацию PostgreSQL
- QA Team за комплексное тестирование
- DevOps Team за CI/CD пайплайны

---

*Последнее обновление: 11.03.2026*

*Версия документа: 1.0.0*
