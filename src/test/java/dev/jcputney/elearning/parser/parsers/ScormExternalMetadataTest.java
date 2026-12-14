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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.jcputney.elearning.parser.api.ModuleFileProvider;
import dev.jcputney.elearning.parser.input.scorm12.Scorm12ADLCP;
import dev.jcputney.elearning.parser.input.scorm12.Scorm12Manifest;
import dev.jcputney.elearning.parser.input.scorm2004.ADLCP;
import dev.jcputney.elearning.parser.input.scorm2004.Scorm2004Manifest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class ScormExternalMetadataTest {

  private static final String PROPERTY = "elearning.parser.validateFileExists";
  private static final List<String> PATHS = List.of("index.html", "missing.html");
  private final String original = System.getProperty(PROPERTY);
  private final ModuleFileProvider provider = mock(ModuleFileProvider.class);

  @AfterEach
  void restoreValidation() {
    if (original == null) {
      System.clearProperty(PROPERTY);
    } else {
      System.setProperty(PROPERTY, original);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void scorm12(boolean enabled) throws Exception {
    prepare(enabled, Scorm12Manifest.NAMESPACE_URI, Scorm12ADLCP.NAMESPACE_URI);
    var parser = new Scorm12Parser(provider);
    var manifest = parser.parseManifest("imsmanifest.xml");
    var files = manifest.getResources().getResourceList().get(0).getFiles();
    assertThat(files.get(0).isExists()).isEqualTo(enabled);
    assertThat(files.get(1).isExists()).isFalse();
    assertThat(files.get(0).getMetadata().getLom()).isNotNull();
    verifyTraversal(enabled);

    files.get(2).setExists(true);
    files.get(0).getMetadata().setLom(null);
    new ScormMetadataLoader(provider).load(manifest);
    assertThat(files.get(0).getMetadata().getLom()).isNotNull();
    assertThat(files.get(2).isExists()).isEqualTo(!enabled);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void scorm2004(boolean enabled) throws Exception {
    prepare(enabled, Scorm2004Manifest.NAMESPACE_URI, ADLCP.NAMESPACE_URI);
    var parser = new Scorm2004Parser(provider);
    var manifest = parser.parseManifest("imsmanifest.xml");
    var files = manifest.getResources().getResourceList().get(0).getFiles();
    assertThat(files.get(0).isExists()).isEqualTo(enabled);
    assertThat(files.get(1).isExists()).isFalse();
    assertThat(files.get(0).getMetadata().getLom()).isNotNull();
    verifyTraversal(enabled);

    files.get(2).setExists(true);
    files.get(0).getMetadata().setLom(null);
    new ScormMetadataLoader(provider).load(manifest);
    assertThat(files.get(0).getMetadata().getLom()).isNotNull();
    assertThat(files.get(2).isExists()).isEqualTo(!enabled);
  }

  private void verifyTraversal(boolean enabled) throws Exception {
    if (enabled) {
      verify(provider).fileExistsBatch(PATHS);
      verify(provider).fileExistsBatch(List.of("second.html"));
      verify(provider, times(2)).fileExistsBatch(anyList());
    } else {
      verify(provider, never()).fileExistsBatch(anyList());
    }
    for (String name : List.of("manifest", "org", "parent", "child", "resource", "file")) {
      verify(provider).getFileContents(name + ".xml");
    }
  }

  private void prepare(boolean enabled, String namespace, String adlcp) throws Exception {
    System.setProperty(PROPERTY, Boolean.toString(enabled));
    String xml = """
        <manifest identifier="M" xmlns="%s" xmlns:adlcp="%s">
          <metadata><adlcp:location>manifest.xml</adlcp:location></metadata>
          <organizations default="O">
            <organization identifier="O">
              <item identifier="P">
                <item identifier="C" identifierref="R">
                  <metadata><adlcp:location>child.xml</adlcp:location></metadata>
                </item>
                <metadata><adlcp:location>parent.xml</adlcp:location></metadata>
              </item>
              <metadata><adlcp:location>org.xml</adlcp:location></metadata>
            </organization>
          </organizations>
          <resources>
            <resource identifier="R" type="webcontent" href="index.html">
              <metadata><adlcp:location>resource.xml</adlcp:location></metadata>
              <file href="index.html">
                <metadata><adlcp:location>file.xml</adlcp:location></metadata>
              </file>
              <file href="missing.html"/>
              <file><metadata/></file>
            </resource>
            <resource identifier="R2" type="webcontent">
              <file href="second.html"/>
            </resource>
            <resource identifier="R3" type="webcontent">
              <file><metadata/></file>
            </resource>
          </resources>
        </manifest>
        """.formatted(namespace, adlcp);
    when(provider.fileExistsBatch(PATHS)).thenAnswer(call -> {
      // Custom providers can sort their batch in place before checking the paths.
      List<String> paths = call.getArgument(0);
      paths.sort(String::compareTo);
      return Map.of("index.html", true);
    });
    when(provider.fileExists(anyString())).thenReturn(true);
    when(provider.getFileContents(anyString())).thenAnswer(call -> {
      String content = "imsmanifest.xml".equals(call.getArgument(0)) ? xml : "<lom/>";
      return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    });
  }
}
