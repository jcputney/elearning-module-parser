/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.parsers;

import dev.jcputney.elearning.parser.api.ParseResult;
import dev.jcputney.elearning.parser.conformance.ParserSpecAdapter;
import dev.jcputney.elearning.parser.impl.access.ZipFileAccess;
import dev.jcputney.elearning.parser.impl.factory.DefaultModuleParserFactory;
import dev.jcputney.elearning.parser.input.scorm12.Scorm12Manifest;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/** Isolate stages on the same ZIP. The independent scores are not additive. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class Scorm12StagesBenchmark {

  @Param("src/test/resources/modules/zips/scorm12.zip")
  public String archive;

  private ZipFileAccess files;
  private Scorm12Parser parser;
  private Scorm12Manifest manifest;
  private ParseResult<?> result;

  @Setup
  public void setup() throws Exception {
    files = new ZipFileAccess(archive);
    parser = (Scorm12Parser) new DefaultModuleParserFactory(files).getParser();
    manifest = parser.parseManifest(Scorm12Parser.MANIFEST_FILE);
    result = parser.parseAndValidate();
  }

  @TearDown
  public void close() throws Exception {
    files.close();
  }

  @Benchmark
  public Object openAndDetect() throws Exception {
    try (var zip = new ZipFileAccess(archive)) {
      return new DefaultModuleParserFactory(zip).getParser();
    }
  }

  @Benchmark
  public Object readAndParseManifest() throws Exception {
    return parser.parseManifest(Scorm12Parser.MANIFEST_FILE);
  }

  @Benchmark
  public Object validate() {
    return parser.validateManifest(manifest);
  }

  @Benchmark
  public Object metadata() throws Exception {
    return parser.extractMetadata(manifest, result.validation());
  }

  @Benchmark
  public String serialize() throws Exception {
    return ParserSpecAdapter.fullJsonForBenchmark(result);
  }

  @Benchmark
  public String fullResponse() throws Exception {
    try (var zip = new ZipFileAccess(archive)) {
      var detected = new DefaultModuleParserFactory(zip).getParser();
      return ParserSpecAdapter.fullJsonForBenchmark(detected.parseAndValidate());
    }
  }
}
