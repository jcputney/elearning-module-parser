/*
 * Copyright (c) 2024-2026 Jonathan Putney
 *
 * Licensed under the Apache License, Version 2.0 (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at the project root LICENSE file
 * or at http://www.apache.org/licenses/LICENSE-2.0
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.api.LoadableMetadata;
import dev.jcputney.elearning.parser.api.ModuleFileProvider;
import dev.jcputney.elearning.parser.input.common.serialization.DurationIso8601Deserializer;
import dev.jcputney.elearning.parser.input.lom.LOM;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Utility class for XML parsing operations used throughout the app.
 * <p>
 * This class provides methods for parsing XML files into Java objects using Jackson's XmlMapper,
 * with appropriate security settings and error handling.
 * </p>
 */
public final class XmlParsingUtils {

  /**
   * Default maximum allowed XML size in bytes (50 MB). XML content exceeding this limit will be
   * rejected to prevent denial-of-service attacks via oversized payloads.
   */
  public static final long DEFAULT_MAX_XML_SIZE = 50L * 1024 * 1024;

  /**
   * System property key for overriding the maximum allowed XML size.
   */
  private static final String MAX_XML_SIZE_PROPERTY = "elearning.parser.maxXmlSize";

  /**
   * A precompiled {@link Pattern} designed to match unescaped ampersand characters in a string.
   * <p>
   * This pattern identifies ampersands that are not part of a valid HTML or XML entity. Unescaped
   * ampersands can lead to parsing issues in XML or HTML processing, and this pattern can be used
   * to locate or replace such occurrences.
   * <p>
   * The regular expression specifically matches: - An ampersand symbol (`&`) that is not
   * immediately followed by: - A numeric character reference (e.g., `&#123;` or `&#x7B;`). - A
   * named HTML/XML entity (e.g., `&amp;`, `&lt;`).
   * <p>
   * This is often used to sanitize or preprocess XML/HTML content before parsing or rendering.
   */
  private static final Pattern UNESCAPED_AMPERSAND_PATTERN = Pattern.compile(
      "&(?!(?:#\\d+|#x[0-9A-Fa-f]+|[A-Za-z][A-Za-z0-9._-]*);)");

  /**
   * A shared, thread-safe XmlMapper instance configured with custom deserializers.
   * Constructed once at class load time to avoid the overhead of repeated XmlMapper creation.
   */
  private static final XmlMapper XML_MAPPER = createConfiguredXmlMapper();
  private static final XMLInputFactory INPUT_FACTORY = createInputFactory();

  private static XMLInputFactory createInputFactory() {
    XMLInputFactory factory = XMLInputFactory.newFactory();
    factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
    factory.setProperty(XMLInputFactory.IS_VALIDATING, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    return factory;
  }

  // StAX providers need not support concurrent factory calls. Parsing uses independent readers.
  private static XMLStreamReader createReader(StringReader input) throws XMLStreamException {
    synchronized (INPUT_FACTORY) {
      return INPUT_FACTORY.createXMLStreamReader(input);
    }
  }

  /**
   * Utility class containing methods and logic for processing and parsing XML data. This class is
   * not intended to be instantiated.
   *
   * <p>
   * The {@code XmlParsingUtils} class provides static methods for configuring XML parsing tools,
   * reading and sanitizing XML content, and converting XML data into Java objects. It also includes
   * methods for loading metadata into specific objects. Each utility method is focused on
   * simplifying common XML processing tasks while ensuring proper error handling and input
   * validation.
   * </p>
   *
   * <p>
   * Since this is a utility class, its constructor is private and throws an {@code AssertionError}
   * if instantiation is attempted. All methods within this class are static and should be accessed
   * directly through the class itself.
   * </p>
   */
  private XmlParsingUtils() {
    throw new AssertionError("Utility class should not be instantiated");
  }

  /**
   * Returns the maximum allowed XML size in bytes. The value can be overridden via the system
   * property {@code elearning.parser.maxXmlSize}. If the property is not set or is not a valid
   * long, the {@link #DEFAULT_MAX_XML_SIZE} is returned.
   *
   * @return the maximum allowed XML size in bytes
   */
  public static long getMaxXmlSize() {
    String override = System.getProperty(MAX_XML_SIZE_PROPERTY);
    if (override != null) {
      try {
        return Long.parseLong(override);
      } catch (NumberFormatException e) {
        // fall through to default
      }
    }
    return DEFAULT_MAX_XML_SIZE;
  }

  /**
   * Creates and configures an XmlMapper with custom deserializers.
   *
   * @return A configured XmlMapper instance
   */
  private static XmlMapper createConfiguredXmlMapper() {
    XmlMapper xmlMapper = new XmlMapper();

    // Configure deserialization features
    xmlMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    // Register custom deserializers
    SimpleModule module = new SimpleModule();
    module.addDeserializer(Duration.class, new DurationIso8601Deserializer());
    xmlMapper.registerModule(module);

    return xmlMapper;
  }

  /**
   * Parses an XML file into an object of the specified class using Jackson's XmlMapper.
   *
   * @param <C> The type of the class to parse the XML into.
   * @param stream The InputStream for the XML file.
   * @param clazz The class to parse the XML into.
   * @return A new instance of the specified class with the parsed XML data.
   * @throws IOException If an error occurs while reading the file.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IllegalArgumentException if stream or clazz is null
   */
  public static <C> C parseXmlToObject(InputStream stream, Class<C> clazz)
      throws IOException, XMLStreamException {
    return parseXmlToObject(stream, clazz, "<unknown>");
  }

  /**
   * Parses an XML file into an object of the specified class using Jackson's XmlMapper.
   *
   * @param <C> The type of the class to parse the XML into.
   * @param stream The InputStream for the XML file.
   * @param clazz The class to parse the XML into.
   * @param filePath The path of the file being parsed for error context.
   * @return A new instance of the specified class with the parsed XML data.
   * @throws IOException If an error occurs while reading the file.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IllegalArgumentException if stream or clazz is null
   */
  public static <C> C parseXmlToObject(InputStream stream, Class<C> clazz, String filePath)
      throws IOException, XMLStreamException {
    return parseXmlToObject(stream, clazz, filePath, getMaxXmlSize());
  }

  /**
   * Parses an XML file into an object of the specified class using Jackson's XmlMapper, with a
   * caller-specified maximum size limit.
   *
   * @param <C> The type of the class to parse the XML into.
   * @param stream The InputStream for the XML file.
   * @param clazz The class to parse the XML into.
   * @param filePath The path of the file being parsed for error context.
   * @param maxSize The maximum allowed size in bytes for the XML content.
   * @return A new instance of the specified class with the parsed XML data.
   * @throws IOException If an error occurs while reading the file or the content exceeds maxSize.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IllegalArgumentException if stream or clazz is null
   */
  public static <C> C parseXmlToObject(InputStream stream, Class<C> clazz, String filePath,
      long maxSize)
      throws IOException, XMLStreamException {
    if (stream == null) {
      throw new IllegalArgumentException("InputStream cannot be null");
    }
    if (clazz == null) {
      throw new IllegalArgumentException("Class cannot be null");
    }

    // Detect encoding
    EncodingDetector.EncodingAwareInputStream encodingAwareStream =
        EncodingDetector.detectEncoding(stream);

    String xmlContent = readStreamToString(encodingAwareStream.inputStream(),
        encodingAwareStream
            .charset(), maxSize);
    String sanitizedXml = sanitizeXmlContent(xmlContent);

    try {
      XmlMapper xmlMapper = XML_MAPPER;
      try (StringReader stringReader = new StringReader(sanitizedXml)) {
        XMLStreamReader reader = createReader(stringReader);
        try {
          return xmlMapper.readValue(reader, clazz);
        } finally {
          reader.close();
        }
      }
    } catch (IOException | XMLStreamException e) {
      String errorMsg = String.format(
          "Failed to parse XML file '%s' to %s (encoding: %s): %s",
          filePath, clazz.getSimpleName(),
          encodingAwareStream
              .charset()
              .name(),
          e.getMessage()
      );

      // Wrap with more context
      if (e instanceof IOException) {
        throw new IOException(errorMsg, e);
      } else {
        throw new XMLStreamException(errorMsg, e);
      }
    }
  }

  /**
   * Loads an external LOM metadata file into the specified LoadableMetadata object.
   * <p>
   * This method reads the external metadata file and sets the LOM object in the LoadableMetadata
   * instance if the file exists and can be parsed.
   * </p>
   * <p>
   * If the external metadata file doesn't exist or can't be parsed, the LoadableMetadata object
   * will not be modified.
   * </p>
   *
   * @param subMetadata The LoadableMetadata object to load the external metadata into.
   * @param fileAccess The FileAccess instance to use for reading the file.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IOException If an error occurs while reading the file.
   * @throws IllegalArgumentException if subMetadata or fileAccess is null
   */
  public static void loadExternalMetadataIntoMetadata(LoadableMetadata subMetadata,
      FileAccess fileAccess)
      throws XMLStreamException, IOException {
    if (subMetadata == null) {
      throw new IllegalArgumentException("LoadableMetadata cannot be null");
    }
    if (fileAccess == null) {
      throw new IllegalArgumentException("FileAccess cannot be null");
    }

    if (subMetadata.getLocation() != null && !subMetadata
        .getLocation()
        .isEmpty()) {
      String metadataPath = subMetadata.getLocation();
      if (fileAccess.fileExists(metadataPath)) {
        try (InputStream fileContents = fileAccess.getFileContents(metadataPath)) {
          LOM lom = parseXmlToObject(fileContents, LOM.class, metadataPath);
          subMetadata.setLom(lom);
        } catch (IOException | XMLStreamException e) {
          String errorMsg = String.format(
              "Failed to load external metadata from '%s' in root '%s': %s",
              metadataPath, fileAccess.getRootPath(), e.getMessage()
          );

          // Re-throw with enhanced context
          if (e instanceof IOException) {
            throw new IOException(errorMsg, e);
          } else {
            throw new XMLStreamException(errorMsg, e);
          }
        }
      }
      // File not found is not an error - metadata is optional
    }
  }

  /**
   * Loads an external LOM metadata file into the specified LoadableMetadata object.
   * <p>
   * This method reads the external metadata file and sets the LOM object in the LoadableMetadata
   * instance if the file exists and can be parsed.
   * </p>
   * <p>
   * If the external metadata file does not exist or cannot be parsed, the LoadableMetadata object
   * will not be modified.
   * </p>
   *
   * @param subMetadata The LoadableMetadata object to load the external metadata into.
   * @param moduleFileProvider The ModuleFileProvider instance to use for reading the file.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IOException If an error occurs while reading the file.
   * @throws IllegalArgumentException if subMetadata or moduleFileProvider is null
   */
  public static void loadExternalMetadataIntoMetadata(LoadableMetadata subMetadata,
      ModuleFileProvider moduleFileProvider)
      throws XMLStreamException, IOException {
    if (subMetadata == null) {
      throw new IllegalArgumentException("LoadableMetadata cannot be null");
    }
    if (moduleFileProvider == null) {
      throw new IllegalArgumentException("ModuleFileProvider cannot be null");
    }

    if (subMetadata.getLocation() != null && !subMetadata
        .getLocation()
        .isEmpty()) {
      String metadataPath = subMetadata.getLocation();
      if (moduleFileProvider.fileExists(metadataPath)) {
        try (InputStream fileContents = moduleFileProvider.getFileContents(metadataPath)) {
          LOM lom = parseXmlToObject(fileContents, LOM.class, metadataPath);
          subMetadata.setLom(lom);
        } catch (IOException | XMLStreamException e) {
          String errorMsg = String.format(
              "Failed to load external metadata from '%s' in module at '%s': %s",
              metadataPath, moduleFileProvider.getRootPath(), e.getMessage()
          );

          // Re-throw with enhanced context
          if (e instanceof IOException) {
            throw new IOException(errorMsg, e);
          } else {
            throw new XMLStreamException(errorMsg, e);
          }
        }
      }
      // File not found is not an error - metadata is optional
    }
  }

  /**
   * Reads the contents of an InputStream into a String using the specified Charset. This method
   * processes the stream in chunks to ensure efficient reading of data.
   *
   * @param stream The InputStream to read data from. Must not be null.
   * @param charset The Charset to use for decoding the InputStream into a String. Must not be
   * null.
   * @return A String containing the content of the InputStream decoded with the specified Charset.
   * @throws IOException If an I/O error occurs while reading from the InputStream.
   */
  private static String readStreamToString(InputStream stream, Charset charset, long maxSize)
      throws IOException {
    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    long totalBytesRead = 0;
    int bytesRead;
    while ((bytesRead = stream.read(buffer)) != -1) {
      totalBytesRead += bytesRead;
      if (totalBytesRead > maxSize) {
        throw new IOException(
            "XML content exceeds maximum allowed size of " + maxSize + " bytes");
      }
      outputStream.write(buffer, 0, bytesRead);
    }
    return outputStream.toString(charset);
  }

  /**
   * Sanitizes the given XML content by replacing unescaped ampersands (&) outside of CDATA sections
   * with properly escaped representations. CDATA sections are preserved as-is.
   *
   * @param xmlContent The input XML content to sanitize. Must not be null.
   * @return A sanitized version of the input XML content with unescaped ampersands replaced.
   */
  private static String sanitizeXmlContent(String xmlContent) {
    if (xmlContent.indexOf('&') == -1) {
      return xmlContent;
    }

    StringBuilder sanitized = new StringBuilder(xmlContent.length());
    int index = 0;
    while (index < xmlContent.length()) {
      int cdataStart = xmlContent.indexOf("<![CDATA[", index);
      if (cdataStart == -1) {
        sanitized.append(replaceBareAmpersands(xmlContent.substring(index)));
        break;
      }

      int cdataEnd = xmlContent.indexOf("]]>", cdataStart);
      if (cdataEnd == -1) {
        sanitized.append(replaceBareAmpersands(xmlContent.substring(index)));
        index = xmlContent.length();
      } else {
        sanitized.append(replaceBareAmpersands(xmlContent.substring(index, cdataStart)));
        sanitized.append(xmlContent, cdataStart, cdataEnd + 3);
        index = cdataEnd + 3;
      }
    }

    return sanitized.toString();
  }

  /**
   * Replaces all occurrences of unescaped ampersands (&) in the given string with their
   * corresponding escaped representation (&amp;).
   *
   * @param segment The input string in which bare ampersands will be replaced. Must not be null.
   * @return A string with all unescaped ampersands replaced with their escaped representation.
   */
  private static String replaceBareAmpersands(String segment) {
    return UNESCAPED_AMPERSAND_PATTERN
        .matcher(segment)
        .replaceAll("&amp;");
  }
}
