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

package dev.jcputney.elearning.parser.input.aicc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.output.metadata.aicc.AiccMetadata;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiccCourseStructureMappingTest {

  @Test
  void separatesStandardColumnsAndCarriesVendorRulesThroughToPrerequisites() throws Exception {
    var row = new CourseStructure();
    row.setAdditionalColumn(" Block ", "A");
    row.setAdditionalColumn("Member", "B");
    row.setAdditionalColumn("Prerequisites", " \"A\" AND *'C' ");
    row.setAdditionalColumn("Attributes", " ca = review, CL = completed ;; MS=80%; TL=exit,msg");
    row.setAdditionalColumn("Vendor", "remediate");
    row.setAdditionalColumn(" ", "ignored");
    assertEquals(Map.of("Vendor", "remediate"), row.getAdditionalColumns());
    assertEquals("remediate", row.getAttribute(" vendor "));
    assertEquals("completed", row.getAttribute("cl"));

    var target = unit("B");
    var manifest = new AiccManifest(new AiccCourse(), List.of(unit("A"), target, unit("C")),
        List.of(), List.of(new CourseStructure("ROOT", "A"), row));
    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(List.of("B"), metadata.getAssignableUnitChildren().get("A"));
    assertEquals(0.8, target.getMasteryScoreNormalized());
    assertEquals(List.of("EXIT", "MSG"), target.getTimeLimitActionNormalized());
    var prerequisite = metadata.getParsedPrerequisites().get(0);
    assertEquals("B", prerequisite.getAssignableUnitId());
    assertFalse(prerequisite.isMandatory());
    assertEquals(List.of("A", "C"), prerequisite.getReferencedAuIds());
    assertEquals(List.of("C"), prerequisite.getOptionalAuIds());
    assertEquals(List.of("A", "C", "AND"), prerequisite.getPostfixTokens());
    var criteria = prerequisite.getCompletionCriteria();
    assertEquals("review", criteria.getCompletionAction());
    assertEquals("completed", criteria.getCompletionLessonStatus());
    assertNull(criteria.getCompletionResultStatus());
    assertEquals(Map.of("VENDOR", "remediate"), criteria.getAdditionalRules());
  }

  @Test
  void explicitUnitScoreWinsAndStructureTimeOverridesUnitTime() throws Exception {
    var target = unit("A");
    target.setMasteryScore("70");
    target.setMaxTimeAllowed("00:30:00");
    var row = new CourseStructure("ROOT", "A");
    row.setAttributes("MasteryScore=95;max_time=PT10M;TLA=exit,message");
    var manifest = new AiccManifest(new AiccCourse(), List.of(target), List.of(), List.of(row));

    assertEquals("A.html", manifest.getLaunchUrl());
    assertEquals(0.7, target.getMasteryScoreNormalized());
    assertEquals(Duration.ofMinutes(10), target.getMaxTimeAllowedNormalized());
    assertEquals(List.of("EXIT", "MESSAGE"), target.getTimeLimitActionNormalized());
    assertNull(target.getCompletionCriteria());
  }

  @ParameterizedTest
  @CsvSource({
      "CA=continue, continue, , ",
      "CL=completed, , completed, ",
      "CR=passed, , , passed"
  })
  void eachCompletionFieldSufficesForLevelTwo(String attributes, String action, String lesson,
      String result) throws Exception {
    var row = new CourseStructure("ROOT", "A");
    row.setAttributes(attributes);
    var target = unit("A");
    var manifest = new AiccManifest(new AiccCourse(), List.of(target), List.of(), List.of(row));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertTrue(metadata.requiresLevel2());
    assertFalse(metadata.requiresLevel3());
    assertEquals(action, target.getCompletionCriteria().getCompletionAction());
    assertEquals(lesson, target.getCompletionCriteria().getCompletionLessonStatus());
    assertEquals(result, target.getCompletionCriteria().getCompletionResultStatus());
  }

  private static AssignableUnit unit(String id) {
    var unit = new AssignableUnit();
    unit.setSystemId(id);
    unit.setFileName(id + ".html");
    return unit;
  }
}
