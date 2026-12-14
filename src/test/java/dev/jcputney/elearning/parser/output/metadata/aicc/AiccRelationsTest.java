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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.input.aicc.AiccManifest;
import dev.jcputney.elearning.parser.input.aicc.CourseStructure;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AiccRelationsTest {

  @Test
  void combinesBlockMembersAndAttributeChildrenInFirstSeenOrder() {
    var root = new CourseStructure("ROOT", "A");
    root.setAttributes("UR=B| C ||B;RT=C|D");
    var manifest = new AiccManifest();
    manifest.setCourseStructures(List.of(root, new CourseStructure("A", "B"),
        new CourseStructure("A", "E")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(Map.of("A", List.of("B", "C", "D", "E")), metadata.getAssignableUnitChildren());
  }

  @Test
  void prerequisiteGraphDeduplicatesTargetsAndIgnoresIncompleteEdges() {
    var manifest = new AiccManifest();
    manifest.setPrerequisitesTable(List.of(
        Map.of("Pre_ID", " A ", "Post_ID", "C"),
        Map.of("Pre_ID", "A", "Post_ID", "B"),
        Map.of("Pre_ID", "A", "Post_ID", " C "),
        Map.of("Pre_ID", "A", "Post_ID", " "),
        Map.of("Post_ID", "D")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(Map.of("A", List.of("C", "B")), metadata.getPrerequisitesGraph());
    assertTrue(metadata.requiresLevel2());
    assertFalse(metadata.requiresLevel3());
  }

  @Test
  void mergesObjectiveRowsAcrossUnitsAndNormalizesMeasures() {
    var manifest = new AiccManifest();
    manifest.setObjectivesRelationTable(List.of(
        Map.of("Objective_ID", "O1", "AU_ID", "A", "Min_Measure", "75%",
            "Weight", "25", "Satisfied", "off", "Status", "p=passed|f=failed"),
        Map.of("Objective_ID", "O1", "AU_ID", "B", "Status", "i=incomplete;bad;=;x="),
        Map.of("Objective_ID", "O1", "AU_ID", "A"),
        Map.of("Objective_ID", " ", "AU_ID", "C")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(List.of("O1"), metadata.getObjectiveIds());
    assertEquals(Map.of("A", List.of("O1"), "B", List.of("O1")), metadata.getObjectivesByAu());
    assertEquals(1, metadata.getObjectiveMetadata().size());
    var objective = metadata.getObjectiveMetadata().get(0);
    assertEquals(List.of("A", "B"), objective.getAssociatedAuIds());
    assertEquals(0.75, objective.getMinNormalizedMeasure());
    assertEquals(0.25, objective.getProgressMeasureWeight());
    assertEquals(Boolean.FALSE, objective.getSatisfiedByMeasure());
    assertEquals(Map.of("p", "passed", "f", "failed", "i", "incomplete"),
        objective.getStatusMap());
    assertTrue(metadata.requiresLevel3());
    assertTrue(metadata.requiresLevel4());
  }

  @Test
  void invalidMeasuresDoNotRaiseTheRequiredLevel() {
    var manifest = new AiccManifest();
    manifest.setObjectivesRelationTable(List.of(Map.of("Objective", "O1",
        "Satisfied", "unknown", "Weight", "invalid", "Min_Measure", "invalid")));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    var objective = metadata.getObjectiveMetadata().get(0);
    assertNull(objective.getSatisfiedByMeasure());
    assertNull(objective.getMinNormalizedMeasure());
    assertNull(objective.getProgressMeasureWeight());
    assertTrue(metadata.requiresLevel3());
    assertFalse(metadata.requiresLevel4());
  }
}
