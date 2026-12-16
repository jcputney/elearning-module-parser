/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.conformance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.api.ParseResult;
import dev.jcputney.elearning.parser.exception.ManifestParseException;
import dev.jcputney.elearning.parser.exception.ModuleDetectionException;
import dev.jcputney.elearning.parser.exception.ModuleException;
import dev.jcputney.elearning.parser.exception.ModuleParsingException;
import dev.jcputney.elearning.parser.impl.access.LocalFileAccess;
import dev.jcputney.elearning.parser.impl.access.ZipFileAccess;
import dev.jcputney.elearning.parser.impl.factory.DefaultModuleParserFactory;
import dev.jcputney.elearning.parser.output.ModuleMetadata;
import dev.jcputney.elearning.parser.output.metadata.aicc.AiccMetadata;
import dev.jcputney.elearning.parser.output.metadata.cmi5.Cmi5Metadata;
import dev.jcputney.elearning.parser.output.metadata.scorm12.Scorm12Metadata;
import dev.jcputney.elearning.parser.output.metadata.scorm2004.Scorm2004Metadata;
import dev.jcputney.elearning.parser.output.metadata.xapi.XapiMetadata;
import dev.jcputney.elearning.parser.validation.ValidationIssue;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Test-only JSON Lines bridge to the shared elearning-parser-spec runner. */
public final class ParserSpecAdapter {

  private static final ObjectMapper JSON = new ObjectMapper();

  // Jackson reflection and immutable map iteration can vary across JVM launches.
  // Sort every JSON object after serialization, including objects nested inside arrays.
  private static final ObjectMapper FULL = JsonMapper.builder()
      .addModule(new JavaTimeModule())
      .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
      .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
      .enable(JsonNodeFeature.WRITE_PROPERTIES_SORTED)
      .build();

  /** Encode a parsed result with the same tree conversion and ordering as protocol 4. */
  public static String fullJsonForBenchmark(ParseResult<?> result) throws IOException {
    return FULL.writeValueAsString(FULL.valueToTree(result));
  }

  private ParserSpecAdapter() {
  }

  public static void main(String[] args) throws IOException, ModuleException {
    var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
    String line;
    while ((line = input.readLine()) != null) {
      output.print(response(JSON.readTree(line)) + "\n");
      output.flush();
    }
  }

  static String response(JsonNode request) throws IOException, ModuleException {
    var result = handle(request);
    return (request.path("protocol").asInt() == 4 ? FULL : JSON).writeValueAsString(result);
  }

  static ObjectNode handle(JsonNode request) throws IOException, ModuleException {
    int protocol = request.has("protocol") ? request.path("protocol").asInt() : 1;
    if (request.has("protocol") && (!request.get("protocol").isIntegralNumber()
        || !request.get("protocol").canConvertToInt() || (protocol < 2 || protocol > 4))) {
      throw new IllegalArgumentException("Unsupported adapter protocol");
    }
    if (!request.isObject() || request.size() != (protocol == 1 ? 1 : 2)
        || !request.path("path").isTextual() || request.get("path").textValue().isBlank()) {
      throw new IllegalArgumentException("Expected a nonempty path and optional protocol");
    }
    String path = request.get("path").textValue();
    if (Files.isDirectory(Path.of(path))) {
      return parse(new LocalFileAccess(path), protocol);
    }
    try (var archive = new ZipFileAccess(path)) {
      return parse(archive, protocol);
    }
  }

  private static ObjectNode parse(FileAccess files, int protocol)
      throws IOException, ModuleException {
    try {
      return metadata(files, protocol);
    } catch (ModuleDetectionException | ManifestParseException | ModuleParsingException e) {
      var category = e instanceof ModuleDetectionException ? "DETECTION" : "PARSE";
      var out = JSON.createObjectNode().put("error", category);
      if (protocol == 4) {
        out.set("validation", FULL.valueToTree(e instanceof ModuleParsingException error
            ? error.getValidationResult() : null));
        return out;
      }
      if (protocol >= 2) {
        var validation = e instanceof ModuleParsingException error
            ? error.getValidationResult() : null;
        List<ValidationIssue> errors = validation == null ? List.of() : validation.getErrors();
        List<ValidationIssue> warnings = validation == null ? List.of() : validation.getWarnings();
        var first = !errors.isEmpty() ? errors.get(0) : warnings.isEmpty() ? null : warnings.get(0);
        String location = protocol == 3 && first != null ? source(files, first.code()) : null;
        diagnostics(out, protocol, errors, warnings, location);
      }
      return out;
    }
  }

  private static String source(FileAccess files, String code) throws IOException {
    if (code.startsWith("AICC_")) {
      return files.listFiles("").stream()
          .filter(name -> name.toLowerCase(java.util.Locale.ROOT).endsWith(".crs"))
          .findFirst().orElseThrow();
    }
    if (code.startsWith("CMI5_")) {
      return "cmi5.xml";
    }
    return code.startsWith("XAPI_") ? "tincan.xml" : "imsmanifest.xml";
  }

  private static void diagnostics(ObjectNode out, int protocol, List<ValidationIssue> errors,
      List<ValidationIssue> warnings, String location) {
    out.putPOJO("errors", codes(errors));
    out.putPOJO("warnings", codes(warnings));
    if (protocol == 3) {
      var diagnostics = out.putArray("diagnostics");
      for (var group : List.of(errors, warnings)) {
        group.stream().sorted(Comparator.comparing(ValidationIssue::code)).forEach(issue ->
            diagnostics.addObject().put("code", issue.code())
                .put("severity", issue.severity().name()).put("location", location));
      }
    }
  }

  private static ObjectNode metadata(FileAccess files, int protocol) throws ModuleException {
    var result = new DefaultModuleParserFactory(files).getParser().parseAndValidate();
    if (protocol == 4) {
      return FULL.valueToTree(result);
    }
    var metadata = result.metadata();
    ObjectNode out = JSON.createObjectNode();
    out.put("moduleType", metadata.getModuleType().name());
    out.putPOJO("edition", metadata.getModuleEditionType());
    out.put("identifier", metadata.getIdentifier());
    out.put("title", metadata.getTitle());
    out.put("description", metadata.getDescription());
    out.put("launchUrl", metadata.getLaunchUrl());
    diagnostics(out, protocol, result.validation().getErrors(),
        result.validation().getWarnings(), metadata.getManifestFile());
    if (protocol >= 2) {
      out.put("version", metadata.getVersion());
      out.put("manifestFile", metadata.getManifestFile());
      out.put("xapiEnabled", metadata.isXapiEnabled());
      out.put("multipleLaunchableUnits", metadata.hasMultipleLaunchableUnits());
      var duration = metadata.getDuration();
      out.put("durationSeconds", duration == null ? null
          : BigDecimal.valueOf(duration.getSeconds()).add(BigDecimal.valueOf(duration.getNano(), 9)));
    }
    var details = details(metadata);
    if (protocol == 3) {
      CourseDetails.addTo(details, metadata);
    }
    out.set("details", details);
    return out;
  }

  private static List<String> codes(List<ValidationIssue> issues) {
    return issues.stream().map(ValidationIssue::code).sorted().toList();
  }

  private static ObjectNode details(ModuleMetadata<?> metadata) {
    ObjectNode out = JSON.createObjectNode();
    if (metadata instanceof Scorm12Metadata scorm) {
      out.putPOJO("masteryScores", scorm.getMasteryScores());
      out.putPOJO("prerequisites", scorm.getPrerequisites());
    } else if (metadata instanceof Scorm2004Metadata scorm) {
      out.putPOJO("completionThresholds", scorm.getCompletionThresholds());
      out.putPOJO("sequencingLevel", scorm.getSequencingLevel());
    } else if (metadata instanceof AiccMetadata aicc) {
      out.putPOJO("unitIds", aicc.getAssignableUnitIds());
      out.putPOJO("prerequisites", aicc.getParsedPrerequisites().stream()
          .map(rule -> Map.of("unitId", rule.getAssignableUnitId(),
              "postfix", rule.getPostfixTokens(), "optional", rule.getOptionalAuIds()))
          .toList());
    } else if (metadata instanceof Cmi5Metadata cmi5) {
      out.putPOJO("unitIds", cmi5.getAssignableUnitIds());
      out.putPOJO("moveOn", cmi5.getMoveOnCriteria());
      out.putPOJO("masteryScores", cmi5.getMasteryScores());
      out.set("courseContextTemplate", cmi5.getCourseContextTemplate());
      out.putPOJO("unitContextTemplates", cmi5.getAssignableUnitContextTemplates());
    } else if (metadata instanceof XapiMetadata xapi) {
      out.putPOJO("activityIds", xapi.getActivities().stream().map(a -> a.getId()).toList());
      out.putPOJO("localizedNames", xapi.getLocalizedNames());
      out.put("activityType", xapi.getActivityType());
    } else {
      throw new IllegalArgumentException("Unknown metadata type");
    }
    return out;
  }
}
