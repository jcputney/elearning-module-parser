/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.input.xapi.tincan;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.deser.FromXmlParser;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads the optional eLearnKit text extension convention, ignoring other vendor elements. */
final class ExtensionReader extends JsonDeserializer<Map<String, String>> {

  static final String NAMESPACE = "https://elearnkit.dev/ns/tincan";

  @Override
  public Map<String, String> deserialize(JsonParser parser, DeserializationContext context)
      throws IOException {
    if (!(parser instanceof FromXmlParser xml)) {
      var type = context.getTypeFactory().constructMapType(Map.class, String.class, String.class);
      return Map.copyOf(context.<Map<String, String>>readValue(parser, type));
    }
    if (!parser.isExpectedStartObjectToken()) {
      parser.skipChildren();
      return Map.of();
    }
    Map<String, String> values = new LinkedHashMap<>();
    while (parser.nextToken() == JsonToken.FIELD_NAME) {
      var reader = xml.getStaxReader();
      boolean extension = "extension".equals(parser.currentName())
          && reader.isStartElement() && NAMESPACE.equals(reader.getNamespaceURI());
      String key = extension ? reader.getAttributeValue(null, "key") : null;
      parser.nextToken();
      if (key == null || key.isBlank()) {
        parser.skipChildren();
        continue;
      }
      JsonNode entry = context.readTree(parser);
      var text = entry.get("");
      if (text != null && text.isValueNode()) {
        values.put(key.trim(), text.asText().trim());
      }
    }
    // XML binding uses local names. Verify the container as well as each child.
    var container = xml.getStaxReader();
    return container.isEndElement() && NAMESPACE.equals(container.getNamespaceURI())
        ? Map.copyOf(values) : Map.of();
  }
}
