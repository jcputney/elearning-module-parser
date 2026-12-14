/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParserSpecAdapterTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir
  Path root;

  @Test
  void rejectsInvalidRequests() throws Exception {
    for (String line : new String[]{"{}", "[]", "{\"path\":false}", "{\"path\":\" \"}",
        "{\"path\":\"example\",\"extra\":true}"}) {
      var request = JSON.readTree(line);
      assertThrows(IllegalArgumentException.class, () -> ParserSpecAdapter.handle(request));
    }
  }

  @Test
  void distinguishesUnknownPackagesFromMalformedManifests() throws Exception {
    Files.writeString(root.resolve("index.html"), "Unknown");
    assertEquals(JSON.readTree("{\"error\":\"DETECTION\"}"), parse(root));
    Files.writeString(root.resolve("cmi5.xml"), "<courseStructure>");
    assertEquals(JSON.readTree("{\"error\":\"PARSE\"}"), parse(root));
  }

  @Test
  void preservesUnicodeAndNullsAcrossDirectoriesAndArchives() throws Exception {
    Path folder = Files.createDirectory(root.resolve("course package"));
    Path manifest = Files.writeString(folder.resolve("tincan.xml"), """
        <tincan xmlns="http://projecttincan.com/tincan.xsd">
          <activities>
            <activity id="https://example.org/lesson" type="https://example.org/type">
              <name lang="fr">Été</name>
              <launch>lesson.html</launch>
            </activity>
          </activities>
        </tincan>
        """);
    Path archive = root.resolve("course.zip");
    try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
      zip.putNextEntry(new ZipEntry("tincan.xml"));
      Files.copy(manifest, zip);
    }
    JsonNode result = parse(folder);
    assertEquals("Été", result.at("/details/localizedNames/fr").textValue());
    assertEquals(JSON.nullNode(), result.required("description"));
    assertEquals(result, parse(archive));
    Files.delete(archive);
  }

  private JsonNode parse(Path path) throws Exception {
    var request = JSON.createObjectNode().put("path", path.toString());
    return JSON.readTree(JSON.writeValueAsBytes(ParserSpecAdapter.handle(request)));
  }
}
