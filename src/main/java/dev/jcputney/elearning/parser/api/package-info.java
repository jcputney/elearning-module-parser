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
/**
 * Detect, parse and validate SCORM 1.2, SCORM 2004, AICC, cmi5 and xAPI packages.
 *
 * <p>Start with a {@link dev.jcputney.elearning.parser.impl.access.ZipFileAccess}
 * for a ZIP archive or a {@link dev.jcputney.elearning.parser.impl.access.LocalFileAccess}
 * for an unpacked directory. Implement {@link FileAccess} to read from another storage provider.
 *
 * <p>Pass the open file source to
 * {@link dev.jcputney.elearning.parser.impl.factory.DefaultModuleParserFactory}.
 * Call {@link ModuleParserFactory#parseModule()} to detect the format and read the metadata.
 * Keep the source open until parsing finishes.
 *
 * <pre>{@code
 * try (var zip = new ZipFileAccess("course.zip")) {
 *   var factory = new DefaultModuleParserFactory(zip);
 *   var metadata = factory.parseModule();
 * }
 * }</pre>
 */
package dev.jcputney.elearning.parser.api;
