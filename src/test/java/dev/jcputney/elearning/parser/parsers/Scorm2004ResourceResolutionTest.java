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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jcputney.elearning.parser.input.scorm2004.Scorm2004Manifest;
import dev.jcputney.elearning.parser.output.metadata.scorm2004.Scorm2004Metadata;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class Scorm2004ResourceResolutionTest {

  @ParameterizedTest
  @CsvSource({
      "'', start.html",
      "'?lang=en', start.html?lang=en",
      "'lang=en', start.html?lang=en"
  })
  void addsItemParametersOnceWithoutChangingTheSharedResource(String parameters,
      String expected) throws Exception {
    var manifest = bind("""
        <item identifier="first" identifierref="r1" parameters="%s"/>
        <item identifier="second" identifierref="r1"/>
        """.formatted(parameters));

    assertEquals(expected, manifest.getLaunchUrlForItem("first"));
    assertEquals("start.html", manifest.getLaunchUrlForItem("second"));
    assertEquals("start.html", manifest.getLaunchUrl());
  }

  @Test
  void skipsUnusableReferencesAndFindsNestedScoInTheDefaultOrganization() throws Exception {
    var manifest = bind("""
        <item identifier="missing" identifierref="unlisted"/>
        <item identifier="empty" identifierref="emptyHref"/>
        <item identifier="folder">
          <item identifier="lesson" identifierref="r1"/>
        </item>
        """);

    assertEquals("Selected course", manifest.getTitle());
    assertEquals("start.html", manifest.getLaunchUrl());
    assertNull(manifest.getLaunchUrlForItem("missing"));
    assertNull(manifest.getLaunchUrlForItem("empty"));
    assertNull(manifest.getLaunchUrlForItem("folder"));
    assertNull(manifest.getLaunchUrlForItem("unknown"));
    assertEquals(Set.of("r1", "r2"), manifest.getSCOIds());
    assertFalse(Scorm2004Metadata.create(manifest, false).hasMultipleLaunchableUnits());
  }

  @Test
  void prefersDirectLaunchOverDescendantsButCountsNestedScos() throws Exception {
    var manifest = bind("""
        <item identifier="folder">
          <item identifier="lesson" identifierref="r1"/>
        </item>
        <item identifier="assessment" identifierref="r2"/>
        """);

    assertEquals("quiz.html", manifest.getLaunchUrl());
    assertTrue(Scorm2004Metadata.create(manifest, false).hasMultipleLaunchableUnits());
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "", "<item identifier='folder'/>", "<item identifier='empty' identifierref='emptyHref'/>"
  })
  void doesNotLaunchAnUnreferencedResourceOrAnotherOrganization(String items) throws Exception {
    var manifest = bind(items);

    assertNull(manifest.getLaunchUrl());
    assertFalse(Scorm2004Metadata.create(manifest, false).hasMultipleLaunchableUnits());
  }

  @Test
  void fallsBackToLomWhenOrganizationHasNoTitleOrResources() throws Exception {
    var manifest = parse("""
        <metadata>
          <lom xmlns="http://ltsc.ieee.org/xsd/LOM">
            <general><title><string language="en">Catalog title</string></title></general>
          </lom>
        </metadata>
        <organizations default="main">
          <organization identifier="main">
            <item identifier="lesson" identifierref="missing"/>
          </organization>
        </organizations>
        """);

    assertEquals("Catalog title", manifest.getTitle());
    assertNull(manifest.getLaunchUrlForItem("lesson"));
    assertTrue(manifest.getSCOIds().isEmpty());
    assertFalse(Scorm2004Metadata.create(manifest, false).hasMultipleLaunchableUnits());
  }

  @Test
  void resolvesSharedDeliveryControlsWithoutOverridingExplicitActivitySettings() throws Exception {
    var manifest = parse("""
        <organizations default="main">
          <organization identifier="main">
            <item identifier="shared">
              <imsss:sequencing IDRef="common"/>
            </item>
            <item identifier="local">
              <imsss:sequencing IDRef="common">
                <imsss:deliveryControls tracked="true" completionSetByContent="true"/>
              </imsss:sequencing>
            </item>
            <item identifier="missing">
              <imsss:sequencing IDRef="unlisted"/>
            </item>
          </organization>
        </organizations>
        <imsss:sequencingCollection>
          <imsss:sequencing ID="other"/>
          <imsss:sequencing ID="common">
            <imsss:deliveryControls tracked="false"/>
          </imsss:sequencing>
        </imsss:sequencingCollection>
        """);

    var metadata = Scorm2004Metadata.create(manifest, false);
    var controls = metadata.getActivityDeliveryControls();

    assertEquals(Set.of("shared", "local"), metadata.getDeliveryControlOverrides());
    assertFalse(controls.get("shared").isTracked());
    assertTrue(controls.get("local").isTracked());
    assertTrue(controls.get("local").isCompletionSetByContent());
    assertTrue(controls.get("missing").isTracked());
    assertFalse(controls.get("missing").isCompletionSetByContent());
  }

  @Test
  void combinesImsAndAdlObjectivesAndIgnoresMissingMappingTargets() throws Exception {
    var manifest = bind("""
        <item identifier="lesson" identifierref="r1">
          <imsss:sequencing>
            <imsss:objectives>
              <imsss:objective objectiveID="lesson-score">
                <imsss:mapInfo targetObjectiveID="course%20score"/>
                <imsss:mapInfo targetObjectiveID=" "/>
              </imsss:objective>
            </imsss:objectives>
            <adlseq:objectives>
              <adlseq:objective objectiveID="external">
                <adlseq:mapInfo targetObjectiveID="course%09score"/>
                <adlseq:mapInfo targetObjectiveID="completion"/>
              </adlseq:objective>
              <adlseq:objective objectiveID="unmapped"/>
            </adlseq:objectives>
          </imsss:sequencing>
        </item>
        """);

    var metadata = Scorm2004Metadata.create(manifest, false);

    assertEquals(Set.of("course score", "completion"), metadata.getGlobalObjectiveIds());
    assertTrue(metadata.getSequencingIndicators().contains("SEQUENCING_OBJECTIVES"));
    assertTrue(metadata.getSequencingIndicators().contains("SEQUENCING_ADL_OBJECTIVES"));
  }

  private static Scorm2004Manifest bind(String items) throws Exception {
    return parse("""
        <organizations default="main">
          <organization identifier="other">
            <title>Other course</title>
            <item identifier="otherLesson" identifierref="r2"/>
          </organization>
          <organization identifier="main">
            <title>Selected course</title>
            %s
          </organization>
        </organizations>
        <resources>
          <resource identifier="r1" type="webcontent" adlcp:scormType="sco" href="start.html"/>
          <resource identifier="r2" type="webcontent" adlcp:scormType="sco" href="quiz.html"/>
          <resource identifier="emptyHref" type="webcontent" adlcp:scormType="asset" href=""/>
        </resources>
        """.formatted(items));
  }

  private static Scorm2004Manifest parse(String body) throws Exception {
    String xml = """
        <manifest identifier="course" xmlns="http://www.imsglobal.org/xsd/imscp_v1p1"
            xmlns:imsss="http://www.imsglobal.org/xsd/imsss"
            xmlns:adlseq="http://www.adlnet.org/xsd/adlseq_v1p3"
            xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_v1p3">
          %s
        </manifest>
        """.formatted(body);
    return Scorm2004ManifestBinding.bind(xml.getBytes(StandardCharsets.UTF_8), "imsmanifest.xml");
  }
}
