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

package dev.jcputney.elearning.parser.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.input.scorm2004.Scorm2004Manifest;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004CourseMetadata;
import dev.jcputney.elearning.parser.output.metadata.scorm2004.Scorm2004Metadata;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ModuleEditionMappingTest {

  @ParameterizedTest
  @CsvSource({
      "CAM 1.3, SCORM_2004_2ND_EDITION",
      "2nd, SCORM_2004_2ND_EDITION",
      "3rd, SCORM_2004_3RD_EDITION",
      "4th, SCORM_2004_4TH_EDITION",
      "2004 4TH EDITION, SCORM_2004_4TH_EDITION",
      "unknown, SCORM_2004",
      ", SCORM_2004"
  })
  void recognizesShortEditionLabelsAndPreservesTheBaseType(String label,
      ModuleEditionType expected) {
    var edition = ModuleEditionType.fromModuleType(ModuleType.SCORM_2004, label);

    assertEquals(expected, edition);
    assertTrue(edition.isScorm2004());
    assertEquals(ModuleType.SCORM_2004, edition.toModuleType());
  }

  @ParameterizedTest
  @CsvSource({"SCORM_12", "AICC", "CMI5", "XAPI"})
  void ignoresScormEditionHintsForOtherFormats(ModuleType type) {
    var edition = ModuleEditionType.fromModuleType(type, "2004 3rd Edition");

    assertFalse(edition.isScorm2004());
    assertEquals(type, edition.toModuleType());
  }

  @ParameterizedTest
  @CsvSource({
      ", adlcp_v1p2, , SCORM_2004_2ND_EDITION",
      "unknown, adlcp_v1p3, ADLCP_V1P2.xsd, SCORM_2004_2ND_EDITION",
      "unknown, adlcp_v1p3, adlcp_v1p3.xsd, SCORM_2004",
      "2004 3rd Edition, adlcp_v1p2, adlcp_v1p2.xsd, SCORM_2004_3RD_EDITION"
  })
  void usesNamespaceAndSchemaHintsOnlyWhenVersionIsUnrecognized(String version,
      String namespace, String schema, ModuleEditionType expected) {
    var manifest = new Scorm2004Manifest();
    var course = new Scorm2004CourseMetadata();
    course.setSchemaVersion(version);
    manifest.setMetadata(course);
    manifest.setAdlcpNamespaceUri("http://www.adlnet.org/xsd/" + namespace);
    manifest.setSchemaLocation(schema);

    assertEquals(expected, Scorm2004Metadata.create(manifest, false).getModuleEditionType());
  }
}
