package com.birch.dss.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import javax.xml.stream.*;
import javax.xml.stream.events.XMLEvent;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Сервис для очистки XML-документов от подписей и бинарных данных.
 * 
 * <p>Этот сервис выполняет потоковую обработку XML с использованием StAX API,
 * что обеспечивает низкое потребление памяти даже при обработке больших документов.</p>
 * 
 * <p>Основные функции очистки:</p>
 * <ul>
 *     <li>Удаление элементов цифровых подписей (XMLDSig)</li>
 *     <li>Удаление элементов с бинарными данными в формате Base64</li>
 *     <li>Сохранение структуры документа без измененных элементов</li>
 * </ul>
 * 
 * <p>Обработка выполняется на пуле потоков {@code boundedElastic}, чтобы не
 * блокировать реактивный Event Loop Netty.</p>
 * 
 * <p>Класс потокобезопасен и может использоваться в многопоточной среде.</p>
 * 
 * @author Senior Java Developer
 * @version 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class XmlCleanerService {

    /**
     * Список пространств имен XML-подписей для удаления.
     * 
     * <p>Значения загружаются из конфигурации {@code application.yml}.</p>
     */
    @Value("${dss.xml.cleanup.signatures}")
    private List<String> signatureNamespaces;

    /**
     * Список имен элементов с бинарными данными для удаления.
     * 
     * <p>Значения загружаются из конфигурации {@code application.yml}.</p>
     */
    @Value("${dss.xml.cleanup.binary-elements}")
    private List<String> binaryElements;

    /**
     * Фабрика для создания XML-событий.
     */
    private final XMLEventFactory eventFactory = XMLEventFactory.newInstance();

    /**
     * Фабрика для чтения XML-событий.
     */
    private final XMLInputFactory inputFactory = XMLInputFactory.newInstance();

    /**
     * Фабрика для записи XML-событий.
     */
    private final XMLOutputFactory outputFactory = XMLOutputFactory.newInstance();

    /**
     * Очищает XML-документ от подписей и бинарных данных.
     * 
     * <p>Метод выполняет потоковую обработку XML с использованием StAX API.
     * Все элементы, соответствующие критериям очистки, пропускаются при записи.</p>
     * 
     * <p>Обработка выполняется асинхронно на пуле потоков {@code boundedElastic}
     * для предотвращения блокировки реактивного Event Loop.</p>
     * 
     * @param xmlContent исходное содержимое XML-документа
     * @return реактивный поток с очищенным XML
     */
    public Mono<String> cleanXml(String xmlContent) {
        return Mono.fromCallable(() -> doCleanXml(xmlContent))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnSuccess(result -> log.debug("XML cleaned successfully, original length: {}, cleaned length: {}", 
                        xmlContent.length(), result.length()))
                .doOnError(error -> log.error("Failed to clean XML", error));
    }

    /**
     * Извлекает имя корневого элемента из XML-документа.
     * 
     * <p>Используется для определения типа хранилища (storage_type).
     * Метод выполняет быструю обработку без полной парсинга документа.</p>
     * 
     * @param xmlContent содержимое XML-документа
     * @return реактивный поток с именем корневого элемента
     */
    public Mono<String> getRootElementName(String xmlContent) {
        return Mono.fromCallable(() -> doGetRootElementName(xmlContent))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnSuccess(rootName -> log.debug("Root element name: {}", rootName))
                .doOnError(error -> log.error("Failed to get root element name", error));
    }

    /**
     * Внутренний метод очистки XML.
     * 
     * <p>Использует StAX для потоковой обработки документа.
     * Создает новый XML-документ, исключая элементы подписей и бинарных данных.</p>
     * 
     * @param xmlContent исходное содержимое XML
     * @return очищенное содержимое XML
     * @throws Exception если произошла ошибка парсинга
     */
    private String doCleanXml(String xmlContent) throws Exception {
        StringWriter writer = new StringWriter();
        XMLEventWriter eventWriter = outputFactory.createXMLEventWriter(writer);
        XMLEventReader eventReader = inputFactory.createXMLEventReader(new StringReader(xmlContent));

        // Флаги для отслеживания вложенности удаляемых элементов
        Set<String> elementsToRemove = new HashSet<>();
        elementsToRemove.addAll(signatureNamespaces);
        elementsToRemove.addAll(binaryElements);

        int skipDepth = 0; // Глубина вложенности пропускаемых элементов

        try {
            while (eventReader.hasNext()) {
                XMLEvent event = eventReader.nextEvent();

                // Обработка начала элемента
                if (event.isStartElement()) {
                    var startElement = event.asStartElement();
                    String elementName = startElement.getName().getLocalPart();
                    String namespaceUri = startElement.getName().getNamespaceURI();

                    // Проверяем, нужно ли пропускать этот элемент
                    boolean shouldSkip = skipDepth > 0 
                            || elementsToRemove.contains(elementName)
                            || elementsToRemove.contains(namespaceUri);

                    if (shouldSkip) {
                        skipDepth++;
                    } else {
                        eventWriter.add(event);
                    }
                }
                // Обработка конца элемента
                else if (event.isEndElement()) {
                    if (skipDepth > 0) {
                        skipDepth--;
                    } else {
                        eventWriter.add(event);
                    }
                }
                // Обработка остальных событий (текст, комментарии, пробелы)
                else if (skipDepth == 0) {
                    eventWriter.add(event);
                }
                // Если skipDepth > 0, пропускаем все вложенные события
            }
        } finally {
            eventReader.close();
            eventWriter.close();
        }

        return writer.toString();
    }

    /**
     * Внутренний метод извлечения имени корневого элемента.
     * 
     * <p>Читает только первое событие StartElement для определения
     * имени корневого элемента.</p>
     * 
     * @param xmlContent содержимое XML
     * @return имя корневого элемента
     * @throws Exception если произошла ошибка парсинга
     */
    private String doGetRootElementName(String xmlContent) throws Exception {
        XMLEventReader eventReader = inputFactory.createXMLEventReader(new StringReader(xmlContent));
        
        try {
            while (eventReader.hasNext()) {
                XMLEvent event = eventReader.nextEvent();
                if (event.isStartElement()) {
                    return event.asStartElement().getName().getLocalPart();
                }
            }
            throw new IllegalStateException("No start element found in XML");
        } finally {
            eventReader.close();
        }
    }

    /**
     * Определяет тип хранилища на основе имени корневого элемента.
     * 
     * <p>Использует маппинг из конфигурации для сопоставления имени
     * корневого элемента с кодом типа хранилища.</p>
     * 
     * @param rootElementName имя корневого элемента
     * @param storageTypeMapping маппинг из конфигурации
     * @return код типа хранилища
     */
    public Long determineStorageType(String rootElementName, 
                                     java.util.Map<String, Long> storageTypeMapping) {
        Long storageType = storageTypeMapping.get(rootElementName);
        if (storageType == null) {
            storageType = storageTypeMapping.getOrDefault("Default", 999L);
        }
        log.debug("Determined storage type: {} for root element: {}", storageType, rootElementName);
        return storageType;
    }
}