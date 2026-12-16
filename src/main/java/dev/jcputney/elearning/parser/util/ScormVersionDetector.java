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

import static dev.jcputney.elearning.parser.enums.ModuleType.SCORM_12;
import static dev.jcputney.elearning.parser.enums.ModuleType.SCORM_2004;
import static dev.jcputney.elearning.parser.parsers.Scorm12Parser.MANIFEST_FILE;

import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.enums.ModuleType;
import java.io.ByteArrayInputStream;
import java.io.CharConversionException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Utility class for detecting the version of SCORM modules based on their manifest files.
 *
 * <p>This class examines the imsmanifest.xml file of a SCORM module to determine whether
 * it's a SCORM 1.2 or SCORM 2004 module. The detection is based on:
 * <ul>
 *   <li>The schema and schemaversion elements in the manifest</li>
 *   <li>The presence of SCORM 2004-specific namespaces</li>
 * </ul>
 *
 * <p>If the version can't be determined with certainty, the class defaults to SCORM 1.2.
 */
public final class ScormVersionDetector {

  private static SAXParserFactory factory;

  /**
   * Private constructor to prevent instantiation.
   */
  private ScormVersionDetector() {
    // Prevent instantiation
  }

  /**
   * Detects the version of a SCORM module based on its manifest file.
   *
   * <p>This method examines the imsmanifest.xml file to determine whether the module
   * is SCORM 1.2 or SCORM 2004. It first checks the schema and schemaversion elements, and if those
   * are inconclusive, it looks for SCORM 2004-specific namespaces.
   *
   * @param fileAccess the FileAccess implementation to use for accessing the manifest file
   * @return the detected SCORM version as a {@link ModuleType} (SCORM_12 or SCORM_2004)
   * @throws ParserConfigurationException if the SAX parser cannot be configured
   * @throws IOException if an I/O error occurs while reading the manifest file
   * @throws SAXException if a parsing error occurs while reading the manifest file
   */
  public static ModuleType detectScormVersion(FileAccess fileAccess)
      throws ParserConfigurationException, IOException, SAXException {
    if (fileAccess == null) {
      throw new IllegalArgumentException("FileAccess cannot be null");
    }

    byte[] bytes = readManifestBytes(fileAccess);
    try {
      return scan(new InputSource(new ByteArrayInputStream(bytes)));
    } catch (SAXException ex) {
      if (!hasCharConversionCause(ex)) {
        throw ex;
      }
      SAXException lastFailure = ex;
      for (Charset charset : fallbackCharsets()) {
        try {
          InputSource source = new InputSource(new StringReader(new String(bytes, charset)));
          source.setEncoding(charset.name());
          return scan(source);
        } catch (SAXException retry) {
          lastFailure = retry;
        }
      }
      throw lastFailure;
    }
  }

  // Share configuration only. Each scan (including a charset retry) owns its parser and handler.
  private static synchronized SAXParser newParser()
      throws ParserConfigurationException, SAXException {
    if (factory == null) {
      SAXParserFactory configured = SAXParserFactory.newInstance();
      configured.setNamespaceAware(true);
      configured.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      configured.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory = configured;
    }
    return factory.newSAXParser();
  }

  private static void denyExternalAccess(SAXParser parser, String property) {
    try {
      parser.setProperty(property, "");
    } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
      // Older providers can lack these properties. Disallowing DOCTYPE above is mandatory.
    }
  }

  private static ModuleType scan(InputSource source)
      throws ParserConfigurationException, SAXException, IOException {
    SAXParser parser = newParser();
    denyExternalAccess(parser, XMLConstants.ACCESS_EXTERNAL_DTD);
    denyExternalAccess(parser, XMLConstants.ACCESS_EXTERNAL_SCHEMA);
    VersionHandler handler = new VersionHandler();
    // Always consume the complete document. A late XML error must still fail detection.
    parser.parse(source, handler);
    return handler.version();
  }

  /**
   * Reads the bytes of the SCORM manifest file (imsmanifest.xml) using the provided
   * {@link FileAccess} implementation.
   *
   * @param fileAccess the FileAccess implementation used to retrieve the manifest file contents
   * @return a byte array containing the contents of the manifest file
   * @throws IOException if an I/O error occurs while reading the manifest file
   */
  private static byte[] readManifestBytes(FileAccess fileAccess) throws IOException {
    var files = fileAccess.listFiles("");
    String manifestFile = FileUtils.findFileIgnoreCase(files, MANIFEST_FILE);

    if (manifestFile == null) {
      throw new IOException("SCORM manifest file not found: " + MANIFEST_FILE);
    }

    try (InputStream inputStream = fileAccess.getFileContents(manifestFile)) {
      return inputStream.readAllBytes();
    }
  }

  /**
   * Checks if the given {@link Throwable} or any of its causes is an instance of
   * {@link CharConversionException}.
   *
   * @param throwable the throwable to check for the presence of a {@link CharConversionException}
   * as the cause or within its causal chain
   * @return {@code true} if the throwable or any cause in its chain is an instance of
   * {@link CharConversionException}, {@code false} otherwise
   */
  private static boolean hasCharConversionCause(Throwable throwable) {
    Throwable current = throwable;
    while (current != null) {
      if (current instanceof CharConversionException) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  /**
   * Provides a list of fallback character sets to be used for decoding when the default character
   * set is unsupported or results in errors.
   *
   * @return a list of fallback {@link Charset} objects, including ISO-8859-1 and Windows-1252, in
   * the order of preference.
   */
  private static List<Charset> fallbackCharsets() {
    return List.of(StandardCharsets.ISO_8859_1, Charset.forName("windows-1252"));
  }

  /** Match the first qualified names and descendant text used by DOM getElementsByTagName. */
  private static final class VersionHandler extends DefaultHandler {

    private final Field schema = new Field("schema", "ADL SCORM".length() + 1);
    private final Field version = new Field("schemaversion", "2004".length());
    private int depth;
    private boolean scorm2004Namespace;

    @Override
    public void startPrefixMapping(String prefix, String uri) {
      if (depth == 0 && "adlcp".equals(prefix)) {
        scorm2004Namespace = uri.contains("adlcp_v1p3") || uri.contains("adlcp_v1p2");
      }
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) {
      depth++;
      schema.start(qName, depth);
      version.start(qName, depth);
    }

    @Override
    public void characters(char[] ch, int start, int length) {
      schema.append(ch, start, length);
      version.append(ch, start, length);
    }

    @Override
    public void endElement(String uri, String localName, String qName) {
      schema.end(depth);
      version.end(depth);
      depth--;
    }

    @Override
    public void error(SAXParseException error) throws SAXException {
      throw error;
    }

    ModuleType version() {
      if ("ADL SCORM".equalsIgnoreCase(schema.text.toString())) {
        if ("1.2".contentEquals(version.text)) {
          return SCORM_12;
        }
        if ("2004".contentEquals(version.text)) {
          return SCORM_2004;
        }
      }
      return scorm2004Namespace ? SCORM_2004 : SCORM_12;
    }
  }

  /** Keep only enough text to distinguish exact matches from longer values and the 2004 prefix. */
  private static final class Field {

    private final String name;
    private final int limit;
    private final StringBuilder text = new StringBuilder();
    private int activeDepth;
    private boolean seen;

    Field(String name, int limit) {
      this.name = name;
      this.limit = limit;
    }

    void start(String qName, int depth) {
      if (!seen && name.equals(qName)) {
        seen = true;
        activeDepth = depth;
      }
    }

    void append(char[] chars, int start, int length) {
      if (activeDepth > 0 && text.length() < limit) {
        text.append(chars, start, Math.min(length, limit - text.length()));
      }
    }

    void end(int depth) {
      if (activeDepth == depth) {
        activeDepth = 0;
      }
    }
  }
}
