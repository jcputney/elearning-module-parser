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

package dev.jcputney.elearning.parser.input.scorm2004.adl.cp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import dev.jcputney.elearning.parser.input.common.PercentType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Covers both XML threshold representations and the structured JSON round trip. */
class CompletionThresholdSerializationTest {

  @Test
  void testSerializationDeserialization() throws Exception {
    ObjectMapper mapper = new ObjectMapper();

    // Create a CompletionThreshold with progressWeight
    CompletionThreshold threshold = new CompletionThreshold();
    threshold.setProgressWeight(new PercentType(new BigDecimal("0.5")));

    // Serialize to JSON
    String json = mapper.writeValueAsString(threshold);
    CompletionThreshold deserialized = mapper.readValue(json, CompletionThreshold.class);

    assertNotNull(deserialized.getProgressWeight());
    assertEquals(new BigDecimal("0.5"), deserialized.getProgressWeight().value());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", " 0.75 ", "1.0"})
  void textThresholdRoundTripsAsStructuredJson(String value) throws Exception {
    String xml = "<completionThreshold>" + value + "</completionThreshold>";
    var threshold = new XmlMapper().readValue(xml, CompletionThreshold.class);
    assertEquals(new BigDecimal(value.trim()).setScale(4),
        threshold.getMinProgressMeasure().getValue());
    assertEquals(true, threshold.getCompletedByMeasure());
    var mapper = new ObjectMapper();
    String json = mapper.writeValueAsString(threshold);
    assertEquals(threshold, mapper.readValue(json, CompletionThreshold.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0.01", "1.01", "invalid", "1e-1"})
  void rejectsInvalidTextThresholds(String value) {
    String xml = "<completionThreshold>" + value + "</completionThreshold>";
    var mapper = new XmlMapper();
    assertThrows(JsonMappingException.class,
        () -> mapper.readValue(xml, CompletionThreshold.class));
  }

  @Test
  void attributeThresholdKeepsExplicitWeightAndCompletionMode() throws Exception {
    String xml = """
        <completionThreshold minProgressMeasure="0.8" progressWeight="0.3"
                             completedByMeasure="false"/>
        """;
    var threshold = new XmlMapper().readValue(xml, CompletionThreshold.class);
    assertEquals(new BigDecimal("0.8000"), threshold.getMinProgressMeasure().getValue());
    assertEquals(new BigDecimal("0.3"), threshold.getProgressWeight().value());
    assertEquals(false, threshold.getCompletedByMeasure());
  }
}
