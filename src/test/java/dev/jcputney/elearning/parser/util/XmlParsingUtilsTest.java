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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.api.LoadableMetadata;
import dev.jcputney.elearning.parser.api.ModuleFileProvider;
import dev.jcputney.elearning.parser.input.lom.LOM;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.xml.stream.XMLStreamException;
import org.junit.jupiter.api.Test;

/**
 * Tests for the {@link XmlParsingUtils} class.
 */
class XmlParsingUtilsTest {

  public static final String ROOT_PATH = "root/path";
  public static final String METADATA_XML = "metadata.xml";

  @Test
  void parseXmlToObjectWithValidXmlReturnsObject() throws Exception {
    String xml = "<TestXmlClass><name>Test</name><value>42</value></TestXmlClass>";
    InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    TestXmlClass result = XmlParsingUtils.parseXmlToObject(stream, TestXmlClass.class);

    assertEquals("Test", result.getName());
    assertEquals(42, result.getValue());
  }

  @Test
  void parseXmlToObjectWithBareAmpersandSanitizesAndParses() throws Exception {
    String xml = "<TextXmlClass><value>Health & Safety</value></TextXmlClass>";
    InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    TextXmlClass result = XmlParsingUtils.parseXmlToObject(stream, TextXmlClass.class);

    assertEquals("Health & Safety", result.getValue());
  }

  @Test
  void parseXmlToObjectWithNullInputStreamThrowsIllegalArgumentException() {
    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.parseXmlToObject(null, TestXmlClass.class));
  }

  @Test
  void parseXmlToObjectWithNullClassThrowsIllegalArgumentException() {
    String xml = "<TestXmlClass><name>Test</name><value>42</value></TestXmlClass>";
    InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.parseXmlToObject(stream, null));
  }

  @Test
  void loadExternalMetadataIntoMetadataWithFileAccessNullLoadableMetadataThrowsIllegalArgumentException() {
    MockFileAccess fileAccess = new MockFileAccess(ROOT_PATH);

    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.loadExternalMetadataIntoMetadata(null, fileAccess));
  }

  @Test
  void loadExternalMetadataIntoMetadataWithFileAccessNullFileAccessThrowsIllegalArgumentException() {
    MockLoadableMetadata metadata = new MockLoadableMetadata(METADATA_XML);

    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.loadExternalMetadataIntoMetadata(metadata, (FileAccess) null));
  }

  @Test
  void loadExternalMetadataIntoMetadataWithFileAccessValidFileSetsLom() throws Exception {
    MockLoadableMetadata metadata = new MockLoadableMetadata(METADATA_XML);
    MockFileAccess fileAccess = new MockFileAccess(ROOT_PATH);
    fileAccess.setFileExists(METADATA_XML, true);
    fileAccess.setFileContents(METADATA_XML, "<lom></lom>");

    XmlParsingUtils.loadExternalMetadataIntoMetadata(metadata, fileAccess);

    assertNotNull(metadata.getLom());
  }

  @Test
  void loadExternalMetadataIntoMetadataWithModuleFileProviderNullLoadableMetadataThrowsIllegalArgumentException() {
    MockModuleFileProvider moduleFileProvider = new MockModuleFileProvider(ROOT_PATH);

    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.loadExternalMetadataIntoMetadata(null, moduleFileProvider));
  }

  @Test
  void loadExternalMetadataIntoMetadataWithModuleFileProviderNullModuleFileProviderThrowsIllegalArgumentException() {
    MockLoadableMetadata metadata = new MockLoadableMetadata(METADATA_XML);

    assertThrows(IllegalArgumentException.class,
        () -> XmlParsingUtils.loadExternalMetadataIntoMetadata(metadata,
            (ModuleFileProvider) null));
  }

  @Test
  void loadExternalMetadataIntoMetadataWithModuleFileProviderValidFileSetsLom()
      throws Exception {
    MockLoadableMetadata metadata = new MockLoadableMetadata(METADATA_XML);
    MockModuleFileProvider moduleFileProvider = new MockModuleFileProvider(ROOT_PATH);
    moduleFileProvider.setFileExists(METADATA_XML, true);
    moduleFileProvider.setFileContents(METADATA_XML, "<lom></lom>");

    XmlParsingUtils.loadExternalMetadataIntoMetadata(metadata, moduleFileProvider);

    assertNotNull(metadata.getLom());
  }

  @Test
  void testOversizedXmlRejected() {
    // Set a very small limit so we don't need to allocate megabytes in a test
    String previousValue = System.getProperty("elearning.parser.maxXmlSize");
    try {
      System.setProperty("elearning.parser.maxXmlSize", "100");
      // Create an InputStream larger than 100 bytes
      byte[] oversized = new byte[200];
      Arrays.fill(oversized, (byte) 'x');
      InputStream stream = new ByteArrayInputStream(oversized);

      assertThatThrownBy(() -> XmlParsingUtils.parseXmlToObject(stream, TestXmlClass.class))
          .isInstanceOf(IOException.class)
          .hasMessageContaining("exceeds maximum allowed size");
    } finally {
      if (previousValue == null) {
        System.clearProperty("elearning.parser.maxXmlSize");
      } else {
        System.setProperty("elearning.parser.maxXmlSize", previousValue);
      }
    }
  }

  @Test
  void testNormalSizedXmlNotRejected() {
    String xml = "<TestXmlClass><name>Test</name><value>42</value></TestXmlClass>";
    InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    assertThatCode(() -> XmlParsingUtils.parseXmlToObject(stream, TestXmlClass.class))
        .doesNotThrowAnyException();
  }

  @Test
  void testConcurrentXmlParsing() throws Exception {
    var pool = Executors.newFixedThreadPool(8);
    var start = new CountDownLatch(1);
    var results = new ArrayList<Future<TestXmlClass>>();
    try {
      for (int i = 0; i < 100; i++) {
        String xml = "<TestXmlClass><value>" + i + "</value></TestXmlClass>";
        results.add(pool.submit(() -> {
          start.await();
          return XmlParsingUtils.parseXmlToObject(
              new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), TestXmlClass.class);
        }));
      }
      start.countDown();
      for (int i = 0; i < results.size(); i++) {
        assertEquals(i, results.get(i).get(10, TimeUnit.SECONDS).getValue());
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void testManifestWithDoctypeRejected() {
    String xml = "<?xml version=\"1.0\"?>\n"
        + "<!DOCTYPE foo [\n"
        + "  <!ENTITY xxe \"test\">\n"
        + "]>\n"
        + "<TestXmlClass><name>&xxe;</name><value>1</value></TestXmlClass>";
    InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    // DTD processing is disabled, so the entity reference will fail. The StAX
    // XMLStreamException may be wrapped as an IOException by Jackson/the error handler.
    assertThatThrownBy(() -> XmlParsingUtils.parseXmlToObject(stream, TestXmlClass.class))
        .isInstanceOfAny(XMLStreamException.class, IOException.class);
  }

  /**
   * A simple test class for XML parsing.
   */
  public static class TestXmlClass {

    private String name;
    private int value;

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public int getValue() {
      return value;
    }

    public void setValue(int value) {
      this.value = value;
    }
  }

  /**
   * A simple test class for XML parsing where text should be preserved.
   */
  public static class TextXmlClass {

    private String value;

    public String getValue() {
      return value;
    }

    public void setValue(String value) {
      this.value = value;
    }
  }

  /**
   * A mock implementation of {@link LoadableMetadata} for testing.
   */
  private static class MockLoadableMetadata implements LoadableMetadata {

    private final String location;
    private LOM lom;

    public MockLoadableMetadata(String location) {
      this.location = location;
    }

    @Override
    public String getLocation() {
      return location;
    }

    @Override
    public LOM getLom() {
      return lom;
    }

    @Override
    public void setLom(LOM lom) {
      this.lom = lom;
    }
  }

  /**
   * A mock implementation of {@link FileAccess} for testing.
   */
  private static class MockFileAccess implements FileAccess {

    private final String rootPath;
    private final Map<String, Boolean> fileExistsResponses = new HashMap<>();
    private final Map<String, String> fileContents = new HashMap<>();

    public MockFileAccess(String rootPath) {
      this.rootPath = rootPath;
    }

    public void setFileExists(String path, boolean exists) {
      fileExistsResponses.put(path, exists);
    }

    public void setFileContents(String path, String contents) {
      fileContents.put(path, contents);
    }

    @Override
    public String getRootPath() {
      return rootPath;
    }

    @Override
    public boolean fileExistsInternal(String path) {
      return fileExistsResponses.getOrDefault(path, false);
    }

    @Override
    public List<String> listFilesInternal(String directoryPath) throws IOException {
      return Collections.emptyList();
    }

    @Override
    public InputStream getFileContentsInternal(String path) throws IOException {
      String contents = fileContents.getOrDefault(path, "");
      return new ByteArrayInputStream(contents.getBytes(StandardCharsets.UTF_8));
    }
  }

  /**
   * A mock implementation of {@link ModuleFileProvider} for testing.
   */
  private static class MockModuleFileProvider implements ModuleFileProvider {

    private final String rootPath;
    private final Map<String, Boolean> fileExistsResponses = new HashMap<>();
    private final Map<String, String> fileContents = new HashMap<>();
    private boolean hasXapiSupport;

    public MockModuleFileProvider(String rootPath) {
      this.rootPath = rootPath;
    }

    public void setFileExists(String path, boolean exists) {
      fileExistsResponses.put(path, exists);
    }

    public void setFileContents(String path, String contents) {
      fileContents.put(path, contents);
    }

    public void setHasXapiSupport(boolean hasXapiSupport) {
      this.hasXapiSupport = hasXapiSupport;
    }

    @Override
    public InputStream getFileContents(String path) throws IOException {
      String contents = fileContents.getOrDefault(path, "");
      return new ByteArrayInputStream(contents.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public boolean fileExists(String path) {
      return fileExistsResponses.getOrDefault(path, false);
    }

    @Override
    public String getRootPath() {
      return rootPath;
    }

    @Override
    public boolean hasXapiSupport() {
      return hasXapiSupport;
    }

    @Override
    public List<String> listFiles(String directory) throws IOException {
      return Collections.emptyList();
    }
  }
}
