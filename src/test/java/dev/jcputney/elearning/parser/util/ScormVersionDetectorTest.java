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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.enums.ModuleType;
import dev.jcputney.elearning.parser.parsers.Scorm12Parser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ScormVersionDetectorTest {

  private static Stream<Arguments> provideManifestData() {
    return Stream.of(
        Arguments.of("""
            <manifest xmlns:adlcp="urn:adlcp_v1p3">
              <schema>ADL <![CDATA[SC]]><b>ORM</b></schema>
              <schemaversion>1.2</schemaversion><schemaversion>2004</schemaversion>
            </manifest>
            """, ModuleType.SCORM_12),
        Arguments.of("""
            <manifest xmlns:x="urn:metadata">
              <x:schema>ADL SCORM</x:schema><schemaversion>2004</schemaversion>
              <child xmlns:adlcp="urn:adlcp_v1p3"/>
            </manifest>
            """, ModuleType.SCORM_12),
        Arguments.of("""
            <manifest><schema>ADL SCORM extra</schema><schemaversion>2004</schemaversion></manifest>
            """, ModuleType.SCORM_12),
        Arguments.of("""
            <manifest xmlns:adlcp="urn:adlcp_v1p3">
              <schema>ADL SCORM</schema><schemaversion>1.20</schemaversion>
            </manifest>
            """, ModuleType.SCORM_2004),
        Arguments.of("""
            <manifest><schemaversion>20<![CDATA[04]]> 3rd Edition</schemaversion>
              <schema>adl scorm</schema></manifest>
            """, ModuleType.SCORM_2004),
        Arguments.of("""
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest>
              <metadata>
                <schema>ADL SCORM</schema>
                <schemaversion>1.2</schemaversion>
              </metadata>
            </manifest>
            """, ModuleType.SCORM_12),
        Arguments.of("""
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest>
              <metadata>
                <schema>ADL SCORM</schema>
                <schemaversion>2004 4th Edition</schemaversion>
              </metadata>
            </manifest>
            """, ModuleType.SCORM_2004),
        Arguments.of("""
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_v1p3">
              <metadata>
                <schema>Some Other Schema</schema>
                <schemaversion>1.0</schemaversion>
              </metadata>
            </manifest>
            """, ModuleType.SCORM_2004),
        Arguments.of("""
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest>
              <metadata>
                <schema>Some Other Schema</schema>
                <schemaversion>1.0</schemaversion>
              </metadata>
            </manifest>
            """, ModuleType.SCORM_12),
        Arguments.of("""
            <?xml version="1.0" encoding="UTF-8"?>
            <manifest>
              <metadata>
                <!-- No schema or schemaversion elements -->
              </metadata>
            </manifest>
            """, ModuleType.SCORM_12)
    );
  }

  @Test
  void detectScormVersionWithNullFileAccessThrowsIllegalArgumentException() {
    assertThrows(IllegalArgumentException.class,
        () -> ScormVersionDetector.detectScormVersion(null));
  }

  @ParameterizedTest
  @MethodSource("provideManifestData")
  void detectScormVersionWithVariousManifests(String manifestContent, ModuleType expectedType)
      throws Exception {
    MockFileAccess fileAccess = new MockFileAccess("root/path");
    fileAccess.setFileContents(manifestContent);

    ModuleType result = ScormVersionDetector.detectScormVersion(fileAccess);
    assertEquals(expectedType, result);
  }

  @Test
  void rejectsMalformedTailAfterConclusiveVersion() {
    MockFileAccess files = new MockFileAccess("root/path");
    files.setFileContents("""
        <manifest><schema>ADL SCORM</schema><schemaversion>2004</schemaversion>
          <resources></manifest>
        """);
    assertThrows(SAXException.class, () -> ScormVersionDetector.detectScormVersion(files));
  }

  private static class MockFileAccess implements FileAccess {

    private final String rootPath;
    private final Map<String, byte[]> fileContents = new HashMap<>();

    MockFileAccess(String rootPath) {
      this.rootPath = rootPath;
    }

    @Override
    public String getRootPath() {
      return rootPath;
    }

    @Override
    public boolean fileExistsInternal(String path) {
      return fileContents.containsKey(path);
    }

    @Override
    public List<String> listFilesInternal(String directoryPath) throws IOException {
      return List.copyOf(fileContents.keySet());
    }

    @Override
    public InputStream getFileContentsInternal(String path) throws IOException {
      byte[] contents = fileContents.get(path);
      if (contents == null) {
        contents = new byte[0];
      }
      return new ByteArrayInputStream(contents);
    }

    void setFileContents(String contents) {
      fileContents.put(Scorm12Parser.MANIFEST_FILE,
          contents.getBytes(StandardCharsets.UTF_8));
    }

    void setFileContents(byte[] contents) {
      fileContents.put(Scorm12Parser.MANIFEST_FILE, contents);
    }
  }

  @Test
  void testXxeAttackBlocked() {
    String xxeManifest = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
        <manifest>
          <metadata>
            <schema>ADL SCORM</schema>
            <schemaversion>1.2</schemaversion>
            <description>&xxe;</description>
          </metadata>
        </manifest>
        """;
    MockFileAccess fileAccess = new MockFileAccess("root/path");
    fileAccess.setFileContents(xxeManifest);

    assertThrows(SAXException.class,
        () -> ScormVersionDetector.detectScormVersion(fileAccess));
  }

  @Test
  void testBillionLaughsBlocked() {
    String billionLaughsManifest = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE lolz [
          <!ENTITY lol "lol">
          <!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
          <!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">
          <!ENTITY lol4 "&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;">
        ]>
        <manifest>
          <metadata>
            <schema>ADL SCORM</schema>
            <schemaversion>1.2</schemaversion>
            <description>&lol4;</description>
          </metadata>
        </manifest>
        """;
    MockFileAccess fileAccess = new MockFileAccess("root/path");
    fileAccess.setFileContents(billionLaughsManifest);

    assertThrows(SAXException.class,
        () -> ScormVersionDetector.detectScormVersion(fileAccess));
  }

  @Test
  void detectScormVersionFallbacksToWindows1252WhenUtf8ParsingFails() throws Exception {
    String manifest = """
        <?xml version=\"1.0\" encoding=\"UTF-8\"?>
        <manifest>
          <metadata>
            <schema>ADL SCORM</schema>
            <schemaversion>1.2</schemaversion>
            <description>Owner\u2019s guide module</description>
          </metadata>
        </manifest>
        """;
    MockFileAccess fileAccess = new MockFileAccess("root/path");
    byte[] cp1252Bytes = manifest.getBytes(Charset.forName("windows-1252"));
    fileAccess.setFileContents(cp1252Bytes);

    ModuleType result = ScormVersionDetector.detectScormVersion(fileAccess);

    assertEquals(ModuleType.SCORM_12, result);
  }
}
