package com.birch.dss.controller;

import com.birch.dss.domain.Document;
import com.birch.dss.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Mono;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Интеграционные тесты для REST-контроллера документов.
 * 
 * <p>Тестирует полные сценарии работы API:</p>
 * <ul>
 *     <li>Сохранение XML-документа (POST)</li>
 *     <li>Получение XML-документа (GET)</li>
 *     <li>Обработка ошибок (404, 400)</li>
 * </ul>
 * 
 * <p>Использует Testcontainers для запуска реального PostgreSQL
 * в Docker-контейнере во время тестов.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see DocumentController
 * @see WebTestClient
 * @see PostgreSQLContainer
 */
@SpringBootTest
@Testcontainers
@AutoConfigureWebTestClient
class DocumentControllerTest {

    /**
     * PostgreSQL контейнер для интеграционных тестов.
     * 
     * <p>Testcontainers автоматически запускает контейнер перед тестами
     * и останавливает после завершения.</p>
     */
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("dss_test")
            .withUsername("test")
            .withPassword("test");

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private DocumentRepository documentRepository;

    /**
     * Пример XML-документа для тестирования.
     */
    private String testXml;

    /**
     * Очищенный XML (ожидаемый результат после сохранения).
     */
    private String expectedCleanXml;

    @DynamicPropertySource
    static void configureTestProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", 
            () -> "r2dbc:postgresql://" + postgres.getHost() + ":" + postgres.getFirstMappedPort() + "/" + postgres.getDatabaseName());
        registry.add("spring.r2dbc.username", postgres::getUsername);
        registry.add("spring.r2dbc.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
    }

    @BeforeEach
    void setUp() {
        // Очищаем базу данных перед каждым тестом
        documentRepository.deleteAll().block();

        testXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Contract>
                <Header>
                    <Number>TEST-001</Number>
                    <Date>2024-05-24</Date>
                </Header>
                <ds:Signature xmlns:ds="http://www.w3.org/2000/09/xmldsig#">
                    <ds:SignatureValue>SIG123</ds:SignatureValue>
                </ds:Signature>
                <Body>
                    <Terms>Test terms</Terms>
                </Body>
            </Contract>
            """;

        expectedCleanXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Contract>
                <Header>
                    <Number>TEST-001</Number>
                    <Date>2024-05-24</Date>
                </Header>
                
                <Body>
                    <Terms>Test terms</Terms>
                </Body>
            </Contract>
            """;
    }

    @Test
    @DisplayName("POST должен сохранять документ и возвращать ID")
    void saveDocument_shouldSaveAndReturnId() {
        // When & Then
        webTestClient.post()
            .uri("/api/v1/documents")
            .contentType(MediaType.APPLICATION_XML)
            .bodyValue(testXml)
            .exchange()
            .expectStatus().isCreated()
            .expectBody()
            .jsonPath("$.storageType").isEqualTo(101)
            .jsonPath("$.id").exists()
            .jsonPath("$.id").isNumber();
    }

    @Test
    @DisplayName("GET должен возвращать сохраненный документ")
    void getDocument_shouldReturnSavedDocument() {
        // Given - сохраняем документ сначала
        Long[] docId = new Long[1];
        
        webTestClient.post()
            .uri("/api/v1/documents")
            .contentType(MediaType.APPLICATION_XML)
            .bodyValue(testXml)
            .exchange()
            .expectStatus().isCreated()
            .expectBody()
            .jsonPath("$.id")
            .value(id -> docId[0] = ((Number) id).longValue());

        // When & Then - получаем документ
        webTestClient.get()
            .uri("/api/v1/documents/101/" + docId[0])
            .exchange()
            .expectStatus().isOk()
            .expectHeader().contentType(MediaType.APPLICATION_XML)
            .expectBody(String.class)
            .value(content -> {
                assertThat(content).contains("Contract");
                assertThat(content).contains("TEST-001");
                assertThat(content).doesNotContain("ds:Signature");
            });
    }

    @Test
    @DisplayName("GET должен возвращать 404 для несуществующего документа")
    void getDocument_shouldReturn404ForNonExistentDocument() {
        // When & Then
        webTestClient.get()
            .uri("/api/v1/documents/101/999999999")
            .exchange()
            .expectStatus().isNotFound()
            .expectBody()
            .jsonPath("$.status").isEqualTo(404)
            .jsonPath("$.error").isEqualTo("Document not found");
    }

    @Test
    @DisplayName("POST должен возвращать 400 для невалидного XML")
    void saveDocument_shouldReturn400ForInvalidXml() {
        // Given
        String invalidXml = "This is not valid XML <>";

        // When & Then
        webTestClient.post()
            .uri("/api/v1/documents")
            .contentType(MediaType.APPLICATION_XML)
            .bodyValue(invalidXml)
            .exchange()
            .expectStatus().isBadRequest();
    }

    @Test
    @DisplayName("Сохраненный документ должен быть очищен от подписей")
    void savedDocument_shouldBeCleanedOfSignatures() {
        // Given
        Long[] docId = new Long[1];

        // When
        webTestClient.post()
            .uri("/api/v1/documents")
            .contentType(MediaType.APPLICATION_XML)
            .bodyValue(testXml)
            .exchange()
            .expectStatus().isCreated()
            .expectBody()
            .jsonPath("$.id")
            .value(id -> docId[0] = ((Number) id).longValue());

        // Then - проверяем в базе данных
        Document savedDoc = documentRepository.findByStorageTypeAndId(101L, docId[0]).block();
        
        assertThat(savedDoc).isNotNull();
        assertThat(savedDoc.getXmlContent()).doesNotContain("ds:Signature");
        assertThat(savedDoc.getXmlContent()).doesNotContain("SignatureValue");
        assertThat(savedDoc.getStorageType()).isEqualTo(101L);
    }

    @Test
    @DisplayName("Документ должен иметь корректную временную метку")
    void savedDocument_shouldHaveCorrectTimestamp() {
        // Given
        Long[] docId = new Long[1];

        // When
        webTestClient.post()
            .uri("/api/v1/documents")
            .contentType(MediaType.APPLICATION_XML)
            .bodyValue(testXml)
            .exchange()
            .expectStatus().isCreated()
            .expectBody()
            .jsonPath("$.id")
            .value(id -> docId[0] = ((Number) id).longValue());

        // Then
        Document savedDoc = documentRepository.findByStorageTypeAndId(101L, docId[0]).block();
        
        assertThat(savedDoc).isNotNull();
        assertThat(savedDoc.getCreatedAt()).isBeforeOrEqualTo(Instant.now());
    }
}