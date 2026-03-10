package com.birch.dss.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Юнит-тесты для сервиса очистки XML.
 * 
 * <p>Тестирует основные функции очистки XML-документов:</p>
 * <ul>
 *     <li>Удаление элементов цифровых подписей</li>
 *     <li>Удаление элементов с бинарными данными</li>
 *     <li>Извлечение имени корневого элемента</li>
 *     <li>Определение типа хранилища</li>
 * </ul>
 * 
 * <p>Использует Reactor StepVerifier для тестирования реактивных потоков.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 * @see XmlCleanerService
 * @see StepVerifier
 */
@SpringBootTest
@TestPropertySource(properties = {
    "dss.xml.cleanup.signatures=http://www.w3.org/2000/09/xmldsig#",
    "dss.xml.cleanup.binary-elements=BinaryData,Attachment",
    "dss.xml.storage-type-mapping.Contract=101,Agreement=102,Default=999"
})
class XmlCleanerServiceTest {

    @Autowired
    private XmlCleanerService xmlCleanerService;

    /**
     * Пример XML с цифровой подписью для тестирования.
     */
    private String xmlWithSignature;

    /**
     * Пример XML с бинарными данными для тестирования.
     */
    private String xmlWithBinaryData;

    /**
     * Пример чистого XML для тестирования.
     */
    private String cleanXml;

    @BeforeEach
    void setUp() {
        xmlWithSignature = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Contract>
                <Header>
                    <Number>12345</Number>
                    <Date>2024-05-24</Date>
                </Header>
                <ds:Signature xmlns:ds="http://www.w3.org/2000/09/xmldsig#">
                    <ds:SignedInfo>
                        <ds:SignatureValue>ABC123</ds:SignatureValue>
                    </ds:SignedInfo>
                </ds:Signature>
                <Body>
                    <Terms>Standard terms</Terms>
                </Body>
            </Contract>
            """;

        xmlWithBinaryData = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Agreement>
                <Id>67890</Id>
                <BinaryData>SGVsbG8gV29ybGQh</BinaryData>
                <Attachment>Base64Content</Attachment>
                <Description>Test agreement</Description>
            </Agreement>
            """;

        cleanXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Contract>
                <Header>
                    <Number>11111</Number>
                </Header>
            </Contract>
            """;
    }

    @Test
    @DisplayName("Очистка XML должна удалять элементы подписи")
    void cleanXml_shouldRemoveSignatureElements() {
        // When
        Mono<String> result = xmlCleanerService.cleanXml(xmlWithSignature);

        // Then
        StepVerifier.create(result)
            .consumeNextWith(cleanedXml -> {
                assertThat(cleanedXml).doesNotContain("ds:Signature");
                assertThat(cleanedXml).doesNotContain("ds:SignedInfo");
                assertThat(cleanedXml).doesNotContain("SignatureValue");
                assertThat(cleanedXml).contains("Contract");
                assertThat(cleanedXml).contains("Header");
                assertThat(cleanedXml).contains("Body");
            })
            .verifyComplete();
    }

    @Test
    @DisplayName("Очистка XML должна удалять бинарные данные")
    void cleanXml_shouldRemoveBinaryDataElements() {
        // When
        Mono<String> result = xmlCleanerService.cleanXml(xmlWithBinaryData);

        // Then
        StepVerifier.create(result)
            .consumeNextWith(cleanedXml -> {
                assertThat(cleanedXml).doesNotContain("BinaryData");
                assertThat(cleanedXml).doesNotContain("Attachment");
                assertThat(cleanedXml).doesNotContain("Base64Content");
                assertThat(cleanedXml).contains("Agreement");
                assertThat(cleanedXml).contains("Description");
            })
            .verifyComplete();
    }

    @Test
    @DisplayName("Извлечение имени корневого элемента должно работать корректно")
    void getRootElementName_shouldReturnCorrectName() {
        // When & Then
        StepVerifier.create(xmlCleanerService.getRootElementName(xmlWithSignature))
            .assertNext(rootName -> assertThat(rootName).isEqualTo("Contract"))
            .verifyComplete();

        StepVerifier.create(xmlCleanerService.getRootElementName(xmlWithBinaryData))
            .assertNext(rootName -> assertThat(rootName).isEqualTo("Agreement"))
            .verifyComplete();
    }

    @Test
    @DisplayName("Определение типа хранилища должно использовать маппинг")
    void determineStorageType_shouldUseMapping() {
        // Given
        Map<String, Long> storageTypeMapping = Map.of(
            "Contract", 101L,
            "Agreement", 102L,
            "Default", 999L
        );

        // When & Then
        assertThat(xmlCleanerService.determineStorageType("Contract", storageTypeMapping))
            .isEqualTo(101L);
        
        assertThat(xmlCleanerService.determineStorageType("Agreement", storageTypeMapping))
            .isEqualTo(102L);
        
        assertThat(xmlCleanerService.determineStorageType("Unknown", storageTypeMapping))
            .isEqualTo(999L);
    }

    @Test
    @DisplayName("Очистка чистого XML должна сохранять структуру")
    void cleanXml_shouldPreserveStructureForCleanXml() {
        // When
        Mono<String> result = xmlCleanerService.cleanXml(cleanXml);

        // Then
        StepVerifier.create(result)
            .consumeNextWith(cleanedXml -> {
                assertThat(cleanedXml).contains("Contract");
                assertThat(cleanedXml).contains("Header");
                assertThat(cleanedXml).contains("Number");
                assertThat(cleanedXml).contains("11111");
            })
            .verifyComplete();
    }
}