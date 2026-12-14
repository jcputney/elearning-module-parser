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
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.jcputney.elearning.parser.exception.ModuleParsingException;
import dev.jcputney.elearning.parser.output.metadata.aicc.AiccMetadata;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiccManifestNormalizationTest {

  @Test
  void unitsInheritCourseDefaultsUnlessTheySpecifyTheirOwnValues()
      throws ModuleParsingException {
    var inherited = unit("A");
    inherited.setMasteryScore(" ");
    var overridden = unit("B");
    overridden.setMasteryScore("0.75");
    overridden.setMaxTimeAllowed("PT90S");
    overridden.setTimeLimitAction("continue,no message");

    var manifest = new AiccManifest(course(), List.of(inherited, overridden), List.of(),
        List.of(new CourseStructure("ROOT", "A"), new CourseStructure("ROOT", "B")));

    var first = manifest.getAssignableUnits().get(0);
    assertEquals("85%", first.getMasteryScore());
    assertEquals(0.85, first.getMasteryScoreNormalized());
    assertEquals("00:10:00", first.getMaxTimeAllowed());
    assertEquals(Duration.ofMinutes(10), first.getMaxTimeAllowedNormalized());
    assertEquals("exit;; message", first.getTimeLimitAction());
    assertEquals(List.of("EXIT", "MESSAGE"), first.getTimeLimitActionNormalized());

    var second = manifest.getAssignableUnits().get(1);
    assertEquals(0.75, second.getMasteryScoreNormalized());
    assertEquals(Duration.ofSeconds(90), second.getMaxTimeAllowedNormalized());
    assertEquals(List.of("CONTINUE", "NO MESSAGE"), second.getTimeLimitActionNormalized());
  }

  @Test
  void invalidExplicitValuesRemainAvailableWithoutFallingBackToDefaults()
      throws ModuleParsingException {
    var unit = unit("A");
    unit.setMasteryScore("unknown");
    unit.setMaxTimeAllowed("invalid");

    var manifest = new AiccManifest(course(), List.of(unit), List.of(),
        List.of(new CourseStructure("ROOT", "A")));

    var normalized = manifest.getAssignableUnits().get(0);
    assertEquals("unknown", normalized.getMasteryScore());
    assertNull(normalized.getMasteryScoreNormalized());
    assertEquals("invalid", normalized.getMaxTimeAllowed());
    assertNull(normalized.getMaxTimeAllowedNormalized());
  }

  @ParameterizedTest
  @CsvSource({
      "MANDATORY=yes;OPTIONAL=yes, *A, true",
      "REQ=0;OPTIONAL=no, A, false",
      "OPTIONAL=y, A, false",
      "OPTIONAL=false, *A, true"
  })
  void explicitFlagsOverrideExpressionAndMandatoryTakesPriorityOverOptional(
      String flags, String expression, boolean expectedMandatory) throws ModuleParsingException {
    var structure = new CourseStructure("ROOT", "B");
    structure.setPrerequisites(expression);
    structure.setAttributes(flags);
    var manifest = new AiccManifest(new AiccCourse(), List.of(unit("A"), unit("B")), List.of(),
        List.of(new CourseStructure("ROOT", "A"), structure));

    var metadata = AiccMetadata.create(manifest, false, "course.crs");

    assertEquals(1, metadata.getParsedPrerequisites().size());
    var prerequisite = metadata.getParsedPrerequisites().get(0);
    assertEquals("B", prerequisite.getAssignableUnitId());
    assertEquals(expectedMandatory, prerequisite.isMandatory());
    assertEquals(List.of("A"), prerequisite.getReferencedAuIds());
    assertEquals(expression.startsWith("*") ? List.of("A") : List.of(),
        prerequisite.getOptionalAuIds());
  }

  private static AiccCourse course() {
    var behavior = new AiccCourse.CourseBehavior();
    behavior.setMasteryScore(" 85% ");
    behavior.setMaxTimeAllowed(" 00:10:00 ");
    behavior.setTimeLimitAction(" exit;; message ");
    var course = new AiccCourse();
    course.setCourseBehavior(behavior);
    return course;
  }

  private static AssignableUnit unit(String id) {
    var unit = new AssignableUnit();
    unit.setSystemId(id);
    unit.setFileName(id + ".html");
    return unit;
  }
}
