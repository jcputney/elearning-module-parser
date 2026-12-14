/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.conformance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.jcputney.elearning.parser.api.FileAccess;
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
import java.util.List;
import java.util.Map;

/** Test-only JSON Lines bridge to the shared elearning-parser-spec runner. */
public final class ParserSpecAdapter {

  private static final ObjectMapper JSON = new ObjectMapper();

  private ParserSpecAdapter() {
  }

  public static void main(String[] args) throws IOException, ModuleException {
    var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
    String line;
    while ((line = input.readLine()) != null) {
      output.println(JSON.writeValueAsString(handle(JSON.readTree(line))));
    }
  }

  static ObjectNode handle(JsonNode request) throws IOException, ModuleException {
    boolean extended = request.has("protocol");
    if (extended && (!request.get("protocol").isIntegralNumber()
        || !"2".equals(request.get("protocol").asText()))) {
      throw new IllegalArgumentException("Unsupported adapter protocol");
    }
    if (!request.isObject() || request.size() != (extended ? 2 : 1) || !request.path("path").isTextual()
        || request.get("path").textValue().isBlank()) {
      throw new IllegalArgumentException("Expected a nonempty path and optional protocol");
    }
    String path = request.get("path").textValue();
    try {
      if (Files.isDirectory(Path.of(path))) {
        return parse(new LocalFileAccess(path), extended);
      }
      try (var archive = new ZipFileAccess(path)) {
        return parse(archive, extended);
      }
    } catch (ModuleDetectionException e) {
      return failure("DETECTION", extended, null);
    } catch (ManifestParseException | ModuleParsingException e) {
      return failure("PARSE", extended, e);
    }
  }

  private static ObjectNode failure(String category, boolean extended, Exception cause) {
    var out = JSON.createObjectNode().put("error", category);
    if (extended) {
      var validation = cause instanceof ModuleParsingException error
          ? error.getValidationResult() : null;
      out.putPOJO("errors", validation == null ? List.of() : codes(validation.getErrors()));
      out.putPOJO("warnings", validation == null ? List.of() : codes(validation.getWarnings()));
    }
    return out;
  }

  private static ObjectNode parse(FileAccess files, boolean extended)
      throws ModuleException {
    var result = new DefaultModuleParserFactory(files).getParser().parseAndValidate();
    var metadata = result.metadata();
    ObjectNode out = JSON.createObjectNode();
    out.put("moduleType", metadata.getModuleType().name());
    out.putPOJO("edition", metadata.getModuleEditionType());
    out.put("identifier", metadata.getIdentifier());
    out.put("title", metadata.getTitle());
    out.put("description", metadata.getDescription());
    out.put("launchUrl", metadata.getLaunchUrl());
    out.putPOJO("errors", codes(result.validation().getErrors()));
    out.putPOJO("warnings", codes(result.validation().getWarnings()));
    if (extended) {
      out.put("version", metadata.getVersion());
      out.put("manifestFile", metadata.getManifestFile());
      out.put("xapiEnabled", metadata.isXapiEnabled());
      out.put("multipleLaunchableUnits", metadata.hasMultipleLaunchableUnits());
      var duration = metadata.getDuration();
      out.put("durationSeconds", duration == null ? null
          : BigDecimal.valueOf(duration.getSeconds()).add(BigDecimal.valueOf(duration.getNano(), 9)));
    }
    out.set("details", details(metadata));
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
