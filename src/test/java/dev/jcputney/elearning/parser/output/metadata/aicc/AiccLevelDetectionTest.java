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

package dev.jcputney.elearning.parser.output.metadata.aicc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.input.aicc.AiccCourse;
import dev.jcputney.elearning.parser.input.aicc.AiccManifest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiccLevelDetectionTest {

  @ParameterizedTest
  @CsvSource({
      "1, false, false, false",
      "2, true, false, false",
      "3, true, true, false",
      "4, true, true, true",
      "unknown, false, false, false",
      "' ', false, false, false"
  })
  void appliesDeclaredLevelWhenNoAdditionalFeaturesArePresent(String level, boolean level2,
      boolean level3, boolean level4) {
    var course = new AiccCourse();
    var details = new AiccCourse.Course();
    details.setLevel(level);
    course.setCourse(details);
    var manifest = new AiccManifest();
    manifest.setCourse(course);

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(level2, metadata.requiresLevel2());
    assertEquals(level3, metadata.requiresLevel3());
    assertEquals(level4, metadata.requiresLevel4());
  }

  @Test
  void preservesRowCountsWithoutInferringLinksFromUnknownHeaders() {
    var manifest = new AiccManifest();
    manifest.setPrerequisitesTable(List.of(Map.of("from", "A", "note", "B")));
    manifest.setObjectivesRelationTable(List.of(Map.of("AU", "A", "note", "O1")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertTrue(metadata.requiresLevel2());
    assertTrue(metadata.requiresLevel3());
    assertFalse(metadata.requiresLevel4());
    assertEquals(1, metadata.getPrerequisitesEdgeCount());
    assertTrue(metadata.getPrerequisitesGraph().isEmpty());
    assertEquals(1, metadata.getObjectivesRelationCount());
    assertTrue(metadata.getObjectivesByAu().isEmpty());
    assertTrue(metadata.getObjectiveMetadata().isEmpty());
  }

  @Test
  void keepsUnassignedObjectivesAndDiscardsEmptyLinksAndInvalidStatuses() {
    var manifest = new AiccManifest();
    manifest.setObjectivesRelationTable(List.of(
        Map.of("Objective", "O1", "AU", " ", "Status", "unknown||=empty", "Satisfied", "yes"),
        Map.of("Objective", "O2", "AU", "", "Status", "passed=complete;;failed=incomplete"),
        Map.of("Objective", " ", "AU", "A")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertTrue(metadata.requiresLevel4());
    assertEquals(List.of("O1", "O2"), metadata.getObjectiveIds());
    assertTrue(metadata.getObjectivesByAu().isEmpty());
    var objectives = metadata.getObjectiveMetadata();
    assertTrue(objectives.get(0).getAssociatedAuIds().isEmpty());
    assertTrue(objectives.get(0).getStatusMap().isEmpty());
    assertEquals(Map.of("passed", "complete", "failed", "incomplete"),
        objectives.get(1).getStatusMap());
  }
}
