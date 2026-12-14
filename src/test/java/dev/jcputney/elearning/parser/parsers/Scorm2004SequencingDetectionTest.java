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

package dev.jcputney.elearning.parser.parsers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.input.scorm2004.SequencingUsageDetector;
import dev.jcputney.elearning.parser.input.scorm2004.SequencingUsageDetector.SequencingIndicator;
import dev.jcputney.elearning.parser.input.scorm2004.SequencingUsageDetector.SequencingLevel;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class Scorm2004SequencingDetectionTest {

  @ParameterizedTest
  @CsvSource({"'', NONE", "false, NONE", "true, FULL"})
  void onlyExplicitGlobalObjectivesRequireSequencing(String value, SequencingLevel level)
      throws Exception {
    String attribute = value.isEmpty() ? "" : "adlseq:objectivesGlobalToSystem='" + value + "'";

    var result = detect(attribute, "");

    assertEquals(level, result.getLevel());
    assertEquals(level == SequencingLevel.FULL,
        result.getIndicators().contains(SequencingIndicator.ORGANIZATION_OBJECTIVES_GLOBAL));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "attemptLimit='2'",
      "attemptAbsoluteDurationLimit='PT1M'",
      "attemptExperiencedDurationLimit='PT1M'",
      "activityAbsoluteDurationLimit='PT1M'",
      "activityExperiencedDurationLimit='PT1M'",
      "beginTimeLimit='2026-01-01T00:00:00Z'",
      "endTimeLimit='2026-01-02T00:00:00Z'"
  })
  void eachActivityOrAttemptLimitIndependentlyRequiresSequencing(String attribute)
      throws Exception {
    var result = detect("", "<imsss:limitConditions " + attribute + "/>");

    assertEquals(SequencingLevel.FULL, result.getLevel());
    assertTrue(result.getIndicators().contains(SequencingIndicator.SEQUENCING_LIMIT_CONDITIONS));
  }

  @ParameterizedTest
  @CsvSource({
      "choice='false', FULL",
      "choiceExit='false', FULL",
      "forwardOnly='true', FULL",
      "useCurrentAttemptObjectiveInfo='false', FULL",
      "useCurrentAttemptProgressInfo='false', FULL",
      "flow='true', MINIMAL",
      "choice='true', MINIMAL"
  })
  void distinguishesFlowFromRestrictiveControlModes(String attribute, SequencingLevel level)
      throws Exception {
    var result = detect("", "<imsss:controlMode " + attribute + "/>");

    assertEquals(level, result.getLevel());
    assertTrue(result.getIndicators().contains(SequencingIndicator.SEQUENCING_CONTROL_MODE));
  }

  @ParameterizedTest
  @CsvSource({
      "true,  false, false, MINIMAL",
      "true,  true,  true,  MINIMAL",
      "true,  false, true,  FULL",
      "true,  true,  false, FULL",
      "false, false, false, FULL"
  })
  void distinguishesTrackedDeliveryFromMixedOrUntrackedDelivery(boolean tracked,
      boolean completion, boolean objective, SequencingLevel level) throws Exception {
    var result = detect("", """
        <imsss:deliveryControls tracked="%s" completionSetByContent="%s"
            objectiveSetByContent="%s"/>
        """.formatted(tracked, completion, objective));

    assertEquals(level, result.getLevel());
    assertTrue(result.getIndicators().contains(SequencingIndicator.SEQUENCING_DELIVERY_CONTROLS));
  }

  @ParameterizedTest
  @CsvSource({
      "limitConditions, activityAbsoluteDurationLimit='PT0S', SEQUENCING_LIMIT_CONDITIONS, NONE",
      "rollupRules, rollupObjectiveSatisfied='false', SEQUENCING_ROLLUP_RULES, FULL",
      "rollupRules, rollupProgressCompletion='false', SEQUENCING_ROLLUP_RULES, FULL",
      "rollupRules, objectiveMeasureWeight='0.5', SEQUENCING_ROLLUP_RULES, FULL",
      "rollupRules, objectiveMeasureWeight='1', SEQUENCING_ROLLUP_RULES, NONE",
      "randomizationControls, selectCount='0', SEQUENCING_RANDOMIZATION, NONE",
      "randomizationControls, selectCount='1', SEQUENCING_RANDOMIZATION, FULL",
      "randomizationControls, reorderChildren='true', SEQUENCING_RANDOMIZATION, FULL",
      "randomizationControls, selectionTiming='once', SEQUENCING_RANDOMIZATION, FULL",
      "randomizationControls, randomizationTiming='never', SEQUENCING_RANDOMIZATION, NONE"
  })
  void ignoresInactiveSettingsButDetectsEffectiveOnes(String element, String attribute,
      SequencingIndicator indicator, SequencingLevel level) throws Exception {
    var result = detect("", "<imsss:" + element + " " + attribute + "/>");

    assertEquals(level, result.getLevel());
    assertEquals(level == SequencingLevel.FULL, result.getIndicators().contains(indicator));
  }

  private static SequencingUsageDetector.Result detect(String organizationAttributes,
      String controls) throws Exception {
    String sequencing = controls.isEmpty() ? ""
        : "<imsss:sequencing>" + controls + "</imsss:sequencing>";
    String xml = """
        <manifest identifier="course" xmlns="http://www.imsglobal.org/xsd/imscp_v1p1"
            xmlns:imsss="http://www.imsglobal.org/xsd/imsss"
            xmlns:adlseq="http://www.adlnet.org/xsd/adlseq_v1p3"
            xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_v1p3">
          <organizations default="org">
            <organization identifier="org" %s>
              <title>Course</title>
              <item identifier="lesson" identifierref="sco">
                <title>Lesson</title>
                %s
              </item>
            </organization>
          </organizations>
          <resources>
            <resource identifier="sco" type="webcontent" adlcp:scormType="sco" href="lesson.html"/>
          </resources>
        </manifest>
        """.formatted(organizationAttributes, sequencing);
    var manifest = Scorm2004ManifestBinding.bind(xml.getBytes(StandardCharsets.UTF_8),
        "imsmanifest.xml");
    return SequencingUsageDetector.detect(manifest);
  }
}
