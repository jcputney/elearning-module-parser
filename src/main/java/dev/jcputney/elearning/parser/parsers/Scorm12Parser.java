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

import dev.jcputney.elearning.parser.api.FileAccess;
import dev.jcputney.elearning.parser.api.ModuleFileProvider;
import dev.jcputney.elearning.parser.api.ParserOptions;
import dev.jcputney.elearning.parser.exception.ModuleException;
import dev.jcputney.elearning.parser.exception.ModuleParsingException;
import dev.jcputney.elearning.parser.input.scorm12.Scorm12Manifest;
import dev.jcputney.elearning.parser.output.ModuleMetadata;
import dev.jcputney.elearning.parser.output.metadata.scorm12.Scorm12Metadata;
import dev.jcputney.elearning.parser.validation.ValidationIssue;
import dev.jcputney.elearning.parser.validation.ValidationResult;
import dev.jcputney.elearning.parser.validators.Scorm12ResourceValidator;
import java.io.IOException;
import javax.xml.stream.XMLStreamException;

/**
 * Parses SCORM 1.2 modules by reading the imsmanifest.xml file and extracting core metadata.
 * <p>
 * This parser extracts key information such as title, description, identifier, launch URL, version,
 * and optional fields like mastery score and custom data, storing them in a standardized
 * {@link ModuleMetadata} object.
 * </p>
 */
public final class Scorm12Parser extends BaseParser<Scorm12Metadata, Scorm12Manifest> {

  /**
   * The name of the manifest file for SCORM 1.2 modules.
   */
  public static final String MANIFEST_FILE = "imsmanifest.xml";

  /**
   * Constructs a Scorm12Parser with the specified FileAccess instance.
   *
   * @param fileAccess An instance of FileAccess for reading files in the module package.
   */
  public Scorm12Parser(FileAccess fileAccess) {
    super(fileAccess);
  }

  /**
   * Constructs a Scorm12Parser with the specified FileAccess instance and parser options.
   *
   * @param fileAccess An instance of FileAccess for reading files in the module package.
   * @param options The parser options to control validation and calculation behavior.
   */
  public Scorm12Parser(FileAccess fileAccess, ParserOptions options) {
    super(fileAccess, options);
  }

  /**
   * Constructs a Scorm12Parser with the specified ModuleFileProvider instance.
   *
   * @param moduleFileProvider An instance of ModuleFileProvider for reading files in the module
   * package.
   */
  public Scorm12Parser(ModuleFileProvider moduleFileProvider) {
    super(moduleFileProvider);
  }

  /**
   * Loads external metadata files referenced in the manifest into the metadata object.
   *
   * @param manifest The SCORM 1.2 manifest object.
   * @throws XMLStreamException If an error occurs while parsing the XML.
   * @throws IOException If an error occurs while reading the file.
   */
  void loadExternalMetadata(Scorm12Manifest manifest) throws XMLStreamException, IOException {
    if (manifest == null) {
      return;
    }

    new ScormMetadataLoader(moduleFileProvider).load(manifest);
  }

  @Override
  protected ValidationResult validateManifest(Scorm12Manifest manifest) {
    Scorm12ResourceValidator validator = new Scorm12ResourceValidator();
    return validator.validate(manifest);
  }

  @Override
  protected Scorm12Metadata extractMetadata(Scorm12Manifest manifest,
      ValidationResult validation)
      throws ModuleException {
    validateRequiredFields(manifest);
    boolean hasXapi = checkForXapi();
    return createMetadata(manifest, hasXapi);
  }

  @Override
  protected String getManifestFileName() {
    return MANIFEST_FILE;
  }

  /**
   * Returns the class type of the SCORM 1.2 manifest.
   *
   * @return The class object representing Scorm12Manifest.
   */
  @Override
  protected Class<Scorm12Manifest> getManifestClass() {
    return Scorm12Manifest.class;
  }

  /**
   * Validates that the manifest contains all required fields.
   *
   * @param manifest The manifest to validate.
   * @throws ModuleParsingException If any required fields are missing.
   */
  private void validateRequiredFields(Scorm12Manifest manifest) throws ModuleParsingException {
    String title = manifest.getTitle();
    String launchUrl = manifest.getLaunchUrl();

    if (title == null || title.isEmpty()) {
      ValidationResult result = ValidationResult.of(
          ValidationIssue.error("SCORM12_MISSING_TITLE",
              String.format("SCORM 1.2 manifest at '%s' is missing required <title> element",
                  moduleFileProvider.getRootPath()),
              "imsmanifest.xml")
      );
      throw result.toException("Failed to parse SCORM 1.2 module");
    }
    if (launchUrl == null || launchUrl.isEmpty()) {
      ValidationResult result = ValidationResult.of(
          ValidationIssue.error("SCORM12_MISSING_LAUNCH_URL",
              String.format(
                  "SCORM 1.2 manifest at '%s' is missing required launch URL in <resource> element",
                  moduleFileProvider.getRootPath()),
              "imsmanifest.xml")
      );
      throw result.toException("Failed to parse SCORM 1.2 module");
    }
  }

  /**
   * Creates a metadata object from the parsed manifest.
   *
   * @param manifest The parsed manifest.
   * @param hasXapi Whether the module has xAPI support.
   * @return A new Scorm12Metadata object.
   */
  private Scorm12Metadata createMetadata(Scorm12Manifest manifest, boolean hasXapi) {
    Scorm12Metadata metadata = Scorm12Metadata.create(manifest, hasXapi);

    // Only calculate module size if enabled in options
    if (options.shouldCalculateModuleSize()) {
      // Calculate and set the module size
      try {
        long totalSize = moduleFileProvider.getTotalSize();
        metadata.setSizeOnDisk(totalSize);
      } catch (IOException e) {
        // Size remains -1 as default - this is not an error
      }
    }

    return metadata;
  }
}
