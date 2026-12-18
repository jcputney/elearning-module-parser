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

package dev.jcputney.elearning.parser.output.metadata.xapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.jcputney.elearning.parser.enums.ModuleEditionType;
import dev.jcputney.elearning.parser.enums.ModuleType;
import dev.jcputney.elearning.parser.input.xapi.tincan.TincanActivity;
import dev.jcputney.elearning.parser.input.xapi.tincan.TincanManifest;
import dev.jcputney.elearning.parser.input.xapi.types.SimpleLangString;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class XapiMetadataTest {

  @Test
  void shouldCreateWithCorrectModuleType() {
    TincanActivity activity = new TincanActivity();
    activity.setId("http://example.com/activity/1");
    activity.setNames(List.of(new SimpleLangString("Test", "en")));

    TincanManifest manifest = new TincanManifest(List.of(activity));
    XapiMetadata metadata = new XapiMetadata(manifest);

    assertThat(metadata.getModuleType()).isEqualTo(ModuleType.XAPI);
    assertThat(metadata.getModuleEditionType()).isEqualTo(ModuleEditionType.XAPI);
    assertThat(metadata.isXapiEnabled()).isTrue();
  }

  @Test
  void shouldNotHaveMultipleLaunchableUnits() {
    TincanActivity activity = new TincanActivity();
    TincanManifest manifest = new TincanManifest(List.of(activity));
    XapiMetadata metadata = new XapiMetadata(manifest);

    assertThat(metadata.hasMultipleLaunchableUnits()).isFalse();
  }

  @Test
  void shouldDelegateToManifest() {
    TincanActivity activity = new TincanActivity();
    activity.setId("http://example.com/activity/1");
    activity.setNames(List.of(new SimpleLangString("Test Course", "en")));

    TincanManifest manifest = new TincanManifest(List.of(activity));
    XapiMetadata metadata = new XapiMetadata(manifest);

    assertThat(metadata.getTitle()).isEqualTo("Test Course");
    assertThat(metadata.getIdentifier()).isEqualTo("http://example.com/activity/1");
  }

  @Test
  void shouldLocalizeOnlyTheLaunchActivityAndKeepTheLastValueForEachLanguage() {
    var first = new TincanActivity();
    first.setId("https://example.org/course");
    first.setNames(List.of(
        new SimpleLangString("Draft", "en"),
        new SimpleLangString("Cours", "fr"),
        new SimpleLangString("Course", "en"),
        new SimpleLangString("Untitled", null)));
    first.setDescriptions(List.of(
        new SimpleLangString("Overview", " "),
        new SimpleLangString(null, "fr")));
    var second = new TincanActivity();
    second.setNames(List.of(new SimpleLangString("Other course", "en")));
    second.setDescriptions(List.of(new SimpleLangString("Other overview", "en")));

    var metadata = new XapiMetadata(new TincanManifest(List.of(first, second)));

    assertThat(metadata.getLaunchActivityId()).isEqualTo("https://example.org/course");
    assertThat(metadata.getLocalizedNames()).containsExactlyInAnyOrderEntriesOf(
        Map.of("en", "Course", "fr", "Cours", "und", "Untitled"));
    assertThat(metadata.getLocalizedDescriptions()).containsOnlyKeys("und")
        .containsEntry("und", "Overview");
  }

  @Test
  void shouldLeaveLocalizationEmptyWithoutALaunchActivity() {
    var metadata = new XapiMetadata(new TincanManifest(List.of()));

    assertThat(metadata.getLaunchActivityId()).isNull();
    assertThat(metadata.getLocalizedNames()).isEmpty();
    assertThat(metadata.getLocalizedDescriptions()).isEmpty();
  }

  @Test
  void localizedLaunchesSurviveTypedJsonRoundTrip() throws Exception {
    var first = new TincanActivity();
    first.setId("https://example.org/course");
    first.setNames(List.of(new SimpleLangString("Course", "en")));
    first.setLaunches(List.of(new SimpleLangString("index.html", "en")));
    var metadata = new XapiMetadata(new TincanManifest(List.of(first)));
    var mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    var copy = mapper.readValue(mapper.writeValueAsBytes(metadata), XapiMetadata.class);
    assertThat(copy.getLocalizedLaunches()).containsEntry("en", "index.html");
    assertThat(copy).isEqualTo(metadata);
  }
}
