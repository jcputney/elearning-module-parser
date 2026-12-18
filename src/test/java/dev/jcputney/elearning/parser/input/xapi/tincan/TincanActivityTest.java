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

package dev.jcputney.elearning.parser.input.xapi.tincan;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TincanActivityTest {

  @Test
  void shouldDeserializeFromXml() throws Exception {
    // Using the standard TinCan format per official XSD schema
    String xml = """
        <activity id="http://example.com/activity/test"
                  type="http://adlnet.gov/expapi/activities/course">
          <name lang="en-US">Test Activity</name>
          <description lang="en-US">Test description</description>
          <launch lang="en-US">index.html</launch>
        </activity>
        """;

    XmlMapper mapper = new XmlMapper();
    TincanActivity activity = mapper.readValue(xml, TincanActivity.class);

    assertThat(activity.getId()).isEqualTo("http://example.com/activity/test");
    assertThat(activity.getType()).isEqualTo("http://adlnet.gov/expapi/activities/course");
    assertThat(activity.getName()).isEqualTo("Test Activity");
    assertThat(activity.getDescription()).isEqualTo("Test description");
    assertThat(activity.getLaunch()).isEqualTo("index.html");
  }

  @Test
  void keepsNamespacedExtensionsAcrossJsonRoundTrips() throws Exception {
    String source = """
        <activity xmlns:e="https://elearnkit.dev/ns/tincan">
          <e:extensions>
            <e:extension key="https://example.org/topic">Maps</e:extension>
            <e:extension key=" https://example.org/topic "> Route  maps </e:extension>
          </e:extensions>
        </activity>
        """;
    var xml = new XmlMapper();
    var activity = xml.readValue(source, TincanActivity.class);
    assertThat(activity.getExtensions()).containsOnlyKeys("https://example.org/topic")
        .containsEntry("https://example.org/topic", "Route  maps");
    var json = new ObjectMapper();
    assertThat(json.readValue(json.writeValueAsBytes(activity), TincanActivity.class))
        .isEqualTo(activity);

    var foreign = source.replace("e:extensions", "extensions");
    assertThat(xml.readValue(foreign, TincanActivity.class).getExtensions()).isEmpty();
  }

  @Test
  void ignoresForeignContainersInEitherOrder() throws Exception {
    var mapper = new XmlMapper();
    String valid = "<e:extensions><e:extension key='topic'>Maps</e:extension></e:extensions>";
    String other = "<v:extensions><v:extension key='topic'>Other</v:extension></v:extensions>";
    for (var children : java.util.List.of(valid + other, other + valid)) {
      var source = "<activity xmlns:e='https://elearnkit.dev/ns/tincan' xmlns:v='urn:vendor'>"
          + children + "</activity>";
      var activity = mapper.readValue(source, TincanActivity.class);
      assertThat(activity.getExtensions()).containsEntry("topic", "Maps");
    }
  }
}
