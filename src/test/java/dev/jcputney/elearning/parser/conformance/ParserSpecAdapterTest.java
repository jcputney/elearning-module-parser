/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.jcputney.elearning.parser.parsers.Scorm12StagesBenchmark;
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
  void stageBenchmarksReturnTheProtocolFourResponse() throws Exception {
    var benchmark = new Scorm12StagesBenchmark();
    benchmark.archive = Path.of("src/test/resources/modules/zips/scorm12.zip")
        .toAbsolutePath().toString();
    var request = JSON.createObjectNode().put("path", benchmark.archive).put("protocol", 4);
    String expected = ParserSpecAdapter.response(request);
    assertTrue(JSON.readTree(expected).hasNonNull("metadata"));
    benchmark.setup();
    try {
      assertEquals(expected, benchmark.serialize());
      assertEquals(expected, benchmark.fullResponse());
    } finally {
      benchmark.close();
    }
  }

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

  @Test
  void fullResponseIncludesTheManifestAndAllValidationProperties() throws Exception {
    var request = JSON.createObjectNode().put("path", root.toString()).put("protocol", 4);
    assertEquals("{\"error\":\"DETECTION\",\"validation\":null}", ParserSpecAdapter.response(request));
    Files.writeString(root.resolve("tincan.xml"), """
        <tincan xmlns="http://projecttincan.com/tincan.xsd">
          <activities><activity id="urn:lesson" type="urn:course">
            <name lang="fr">Été</name><launch>lesson.html</launch>
          </activity></activities>
        </tincan>
        """);
    String wire = ParserSpecAdapter.response(request);
    var tree = JSON.readTree(wire);
    assertEquals("Été", tree.at("/metadata/manifest/activities/0/names/0/value").textValue());
    assertEquals(JSON.nullNode(), tree.at("/metadata/manifest/activities/0/descriptions"));
    assertEquals("urn:lesson", tree.at("/metadata/launchActivityId").textValue());
    assertEquals("{\"allIssues\":[],\"errors\":[],\"valid\":true,\"warnings\":[]}",
        tree.required("validation").toString());
    assertEquals(wire, ParserSpecAdapter.response(request));
  }

  @Test
  void rejectsUnsupportedProtocols() {
    var request = JSON.createObjectNode().put("path", root.toString());
    assertThrows(IllegalArgumentException.class,
        () -> ParserSpecAdapter.handle(request.put("protocol", 5)));
    assertThrows(IllegalArgumentException.class,
        () -> ParserSpecAdapter.handle(request.put("protocol", "2")));
  }

  @Test
  void preservesFatalDiagnosticsWithProtocolTwo() throws Exception {
    Files.writeString(root.resolve("tincan.xml"), """
        <tincan xmlns="http://projecttincan.com/tincan.xsd">
          <activities>
            <activity id="https://example.org/lesson" type="https://example.org/type">
              <name lang="en">Map</name>
            </activity>
          </activities>
        </tincan>
        """);
    assertEquals(JSON.readTree("""
        {"error":"PARSE","errors":["XAPI_MISSING_LAUNCH_URL"],"warnings":[]}
        """), extended(root));
    assertEquals(JSON.readTree("{\"error\":\"PARSE\"}"), parse(root));
  }

  @Test
  void preservesVersionAndFractionalDurationOnlyWhenRequested() throws Exception {
    Files.writeString(root.resolve("imsmanifest.xml"), """
        <manifest identifier="map" version="2.7" xmlns="http://www.imsglobal.org/xsd/imscp_v1p1"
            xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_v1p3">
          <metadata>
            <schema>ADL SCORM</schema><schemaversion>2004 2nd Edition</schemaversion>
            <lom xmlns="http://ltsc.ieee.org/xsd/LOM">
              <technical><duration><duration>PT1M0.25S</duration></duration></technical>
            </lom>
          </metadata>
          <organizations default="org">
            <organization identifier="org"><title>Map</title>
              <item identifier="unit" identifierref="res"><title>Lesson</title></item>
            </organization>
          </organizations>
          <resources>
            <resource identifier="res" type="webcontent" adlcp:scormType="sco" href="map.html"/>
          </resources>
        </manifest>
        """);
    var result = extended(root);
    assertEquals("2.7", result.required("version").textValue());
    assertEquals("imsmanifest.xml", result.required("manifestFile").textValue());
    assertEquals(60.25, result.required("durationSeconds").doubleValue());
    assertEquals(JSON.readTree("false"), result.required("xapiEnabled"));
    assertEquals(JSON.readTree("false"), result.required("multipleLaunchableUnits"));
    assertFalse(parse(root).has("durationSeconds"));
  }

  @Test
  void reportsRelativeSourceForFatalIssuesOnlyOnProtocolThree() throws Exception {
    Files.writeString(root.resolve("tincan.xml"), """
        <tincan xmlns="http://projecttincan.com/tincan.xsd">
          <activities><activity id="https://example.org/lesson" type="https://example.org/type">
            <name lang="en">Map</name>
          </activity></activities>
        </tincan>
        """);
    assertEquals(JSON.readTree("""
        [{"code":"XAPI_MISSING_LAUNCH_URL","severity":"ERROR","location":"tincan.xml"}]
        """), latest().required("diagnostics"));
    assertFalse(extended(root).has("diagnostics"));
  }

  @Test
  void readsLocalizedLaunchesAndOnlyTheNamespacedExtensions() throws Exception {
    Files.writeString(root.resolve("tincan.xml"), """
        <tincan xmlns="http://projecttincan.com/tincan.xsd"
            xmlns:e="https://elearnkit.dev/ns/tincan">
          <activities><activity id="https://example.org/lesson" type="https://example.org/type">
            <name lang="en">Map</name>
            <launch>index.html</launch><launch lang="fr">carte.html</launch>
            <e:extensions>
              <extension key="other">skip</extension>
              <e:extension key="https://example.org/topic"> Maps &amp; routes </e:extension>
              <e:extension key="  ">skip</e:extension>
            </e:extensions>
          </activity></activities>
        </tincan>
        """);
    var result = latest();
    assertEquals("index.html", result.required("launchUrl").textValue());
    assertEquals(JSON.readTree("""
        {"und":"index.html","fr":"carte.html"}
        """), result.at("/details/localizedLaunches"));
    assertEquals(JSON.readTree("""
        {"https://example.org/topic":"Maps & routes"}
        """), result.at("/details/extensions"));
    assertFalse(extended(root).required("details").has("extensions"));
  }

  private JsonNode latest() throws Exception {
    var request = JSON.createObjectNode().put("path", root.toString()).put("protocol", 3);
    return JSON.readTree(JSON.writeValueAsBytes(ParserSpecAdapter.handle(request)));
  }

  private JsonNode extended(Path path) throws Exception {
    var request = JSON.createObjectNode().put("path", path.toString()).put("protocol", 2);
    return JSON.readTree(JSON.writeValueAsBytes(ParserSpecAdapter.handle(request)));
  }

  private JsonNode parse(Path path) throws Exception {
    var request = JSON.createObjectNode().put("path", path.toString());
    return JSON.readTree(JSON.writeValueAsBytes(ParserSpecAdapter.handle(request)));
  }
}
