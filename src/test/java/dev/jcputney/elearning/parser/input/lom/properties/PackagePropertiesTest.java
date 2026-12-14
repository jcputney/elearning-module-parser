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

package dev.jcputney.elearning.parser.input.lom.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.jcputney.elearning.parser.input.lom.LOM;
import dev.jcputney.elearning.parser.util.XmlParsingUtils;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class PackagePropertiesTest {

  @Test
  void readsPlayerSettingsFromTechnicalMetadata() throws Exception {
    var properties = readProperties();

    var controls = properties.getControls();
    assertEquals(StatusDisplayType.SEPARATE, controls.getStatusDisplay());
    assertEquals(YesNoType.YES, controls.getEnableFlowNav());
    assertEquals(YesNoType.NO, controls.getEnableChoiceNav());
    var stage = properties.getAppearance().getDisplayStage();
    assertEquals(BigInteger.valueOf(800), stage.getRequired().getWidth());
    assertEquals(BigInteger.valueOf(1280), stage.getDesired().getWidth());
    assertEquals(YesNoType.YES, stage.getDesired().getFullscreen());

    var behavior = properties.getBehavior();
    assertEquals(LaunchType.NEW_WINDOW_AFTER_CLICK, behavior.getLaunch().getSco());
    assertEquals(LaunchType.FRAMESET, behavior.getLaunch().getPlayer());
    var exits = behavior.getExitActions();
    assertEquals(ExitActionType.CONTINUE, exits.getIntermediateSco().getSatisfied().getNormal());
    assertEquals(ExitActionType.MESSAGE_PAGE,
        exits.getIntermediateSco().getNotSatisfied().getNormal());
    assertEquals(ExitActionType.EXIT_NO_CONFIRMATION,
        exits.getFinalSco().getSatisfied().getNormal());
    assertEquals(ScoreRollupType.FIXED_AVERAGE, behavior.getScoreRollupMode());
    assertEquals(4, behavior.getNumberOfScoringObjects());
    assertEquals(new BigDecimal("0.85"), behavior.getThresholdScoreForCompletion());
    assertEquals(OfflineSynchModeType.MOST_COMPLETE, properties.getRsop().getOfflineSynchMode());
    assertEquals(YesNoType.NO, properties.getHeuristics().getIsIncompleteScoreMeaningful());
  }

  @Test
  void preservesNestedSettingsAndEnumSpellingsAcrossJsonRoundTrip() throws Exception {
    var properties = readProperties();
    var mapper = new ObjectMapper();
    var json = mapper.readTree(mapper.writeValueAsBytes(properties));

    assertEquals("new window,after click", json.at("/behavior/launch/sco").textValue());
    assertEquals("suspend_all", json.at("/behavior/returnToLmsAction").textValue());
    assertEquals("when exit is not suspend", json.at("/behavior/resetRtTiming").textValue());
    assertEquals(60, json.at("/behavior/communications/commitFrequency").intValue());
    assertEquals("yes", json.at("/behavior/debug/includeTimestamps").textValue());
    assertEquals("no", json.at("/behavior/history/captureHistoryDetailed").textValue());

    var restored = mapper.treeToValue(json, PackageProperties.class);
    assertEquals(properties, restored);
    assertEquals(properties.hashCode(), restored.hashCode());

    restored.getBehavior().getCommunications().setCommitFrequency(120);
    assertNotEquals(properties, restored);
  }

  private static PackageProperties readProperties() throws Exception {
    String path = "/lom/package-properties.xml";
    try (var input = PackagePropertiesTest.class.getResourceAsStream(path)) {
      assertNotNull(input);
      var lom = XmlParsingUtils.parseXmlToObject(input, LOM.class);
      return lom.getTechnical().getPackageProperties();
    }
  }
}
