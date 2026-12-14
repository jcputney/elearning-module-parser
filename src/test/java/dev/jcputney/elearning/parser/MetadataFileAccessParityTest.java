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

package dev.jcputney.elearning.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.jcputney.elearning.parser.impl.access.InMemoryFileAccess;
import dev.jcputney.elearning.parser.impl.access.LocalFileAccess;
import dev.jcputney.elearning.parser.impl.factory.DefaultModuleParserFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MetadataFileAccessParityTest {

  @ParameterizedTest
  @CsvSource({
      "aicc/complex, intro.html",
      "scorm12/PrerequisitesTest_SCORM12, module1.html",
      "scorm2004/SequencingRandomTest_SCORM20043rdEdition, shared/launchpage.html?content=playing",
      "cmi5/multi_au_framed, index.html?pages=1&complete=launch",
      "xapi/basic_course, index.html"
  })
  void directoryAndZipProduceEquivalentMetadata(String fixture, String launchUrl) throws Exception {
    Path root = Path.of("src/test/resources/modules", fixture);
    var directory = new DefaultModuleParserFactory(new LocalFileAccess(root.toString()));
    var expected = directory.getParser().parseOnly();

    try (var archive = new InMemoryFileAccess(zip(root))) {
      var actual = new DefaultModuleParserFactory(archive).getParser().parseOnly();

      assertEquals(launchUrl, expected.getLaunchUrl());
      assertEquals(expected.getLaunchUrl(), actual.getLaunchUrl());
      assertEquals(expected.getTitle(), actual.getTitle());
      assertEquals(expected.getModuleEditionType(), actual.getModuleEditionType());
      assertEquals(expected, actual);
      assertEquals(expected.hashCode(), actual.hashCode());
    }
  }

  private static byte[] zip(Path root) throws IOException {
    var bytes = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(bytes); var paths = Files.walk(root)) {
      for (Path file : paths.filter(Files::isRegularFile).toList()) {
        zip.putNextEntry(new ZipEntry(root.relativize(file).toString().replace('\\', '/')));
        Files.copy(file, zip);
        zip.closeEntry();
      }
    }
    return bytes.toByteArray();
  }
}
