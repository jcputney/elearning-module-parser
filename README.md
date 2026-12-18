# eLearning Parser for Java

[![Build][build-badge]][build-link]
[![Test coverage][coverage-badge]][coverage-link]
[![License][license-badge]][license-link]
[![Maven Central][maven-badge]][maven-link]
[![Java 17+][java-badge]][java-link]

A production-ready Java 17 library for parsing and validating SCORM 1.2, SCORM 2004, AICC, cmi5, and
xAPI/TinCan modules. The parser normalizes metadata across formats, making it simple to integrate
new eLearning packages into LMS platforms, content pipelines, and QA tooling.

## Highlights

- Auto-detects SCORM 1.2, SCORM 2004 (editions 2-4), AICC, cmi5, and xAPI/TinCan manifests via
  pluggable detectors
- Produces typed metadata (`Scorm2004Metadata`, `Scorm12Metadata`, `AiccMetadata`, `Cmi5Metadata`,
  `XapiMetadata`) with consistent accessors for titles, launch URLs, structure, and mastery data
- Uses storage-agnostic `FileAccess` strategies (local directories, ZIP files, AWS S3 SDK v1/v2,
  in-memory payloads, and cached wrappers)
- Emits rich domain exceptions (`ModuleDetectionException`, `ManifestParseException`,
  `ModuleParsingException`) for graceful error handling
- Supports progress and event listeners for observability, plus optional SCORM 2004 schema
  validation
- Backed by extensive unit, integration, and property-based tests with real-world fixtures

## Maven Coordinates

The library is published to Maven Central.

### Maven

```xml
<dependency>
   <groupId>dev.jcputney</groupId>
   <artifactId>elearning-module-parser</artifactId>
   <version>1.2.4</version>
</dependency>
```

### Gradle (Kotlin DSL)

```kotlin
implementation("dev.jcputney:elearning-module-parser:1.2.4")
```

### Optional dependencies

Add one of the AWS SDKs to enable S3-backed storage:

```xml
<!-- Recommended: AWS SDK v2 -->
<dependency>
   <groupId>software.amazon.awssdk</groupId>
   <artifactId>s3</artifactId>
   <version>2.32.5</version>
</dependency>
<!-- Alternatively: AWS SDK v1 -->
<dependency>
   <groupId>com.amazonaws</groupId>
   <artifactId>aws-java-sdk-s3</artifactId>
   <version>1.12.788</version>
</dependency>
```

## Quick Start

```java
try(ZipFileAccess access = new ZipFileAccess("path/to/module.zip")) {
   ModuleParserFactory factory = new DefaultModuleParserFactory(access);
   ModuleParser<?> parser = factory.getParser();
   ModuleMetadata<?> metadata = parser.parse();
   
   System.out.println("Module Type: "+metadata.getModuleType());
   System.out.println("Title: "+metadata.getTitle());
   System.out.println("Launch URL: "+metadata.getLaunchUrl());
}
```

## Supported Formats

- **SCORM 1.2**: detected via `imsmanifest.xml` using the SCORM 1.2 namespace; exposes the
  organization tree, prerequisites, and mastery data.
- **SCORM 2004**: detected via `imsmanifest.xml` with SCORM 2004 namespaces; surfaces edition
  details, sequencing, rollup rules, and delivery controls.
  A decimal `adlcp:completionThreshold` such as `0.75` enables measure-based completion at
  that value with a progress weight of 1. Attribute-based thresholds retain their own settings.
- **AICC**: detected by a `.crs` descriptor containing a `[Course]` section; parses assignable units
  and prerequisite graphs.
- **cmi5**: detected by the presence of `cmi5.xml`; provides AU metadata, move-on criteria,
  mastery scores, launch methods, activity types, launch parameters, AU entitlement keys, and
  any course/AU-scoped `contextTemplate` extension data present in the manifest.
  Absent course and AU context templates remain Java `null` after a JSON round trip.
- **xAPI/TinCan** uses the first activity in `tincan.xml` for the launch URL, identifier,
  activity type, and localized names and descriptions. The parser retains all activities.
  A later activity cannot supply a missing launch URL for the first.
  `XapiMetadata.getLocalizedLaunches()` maps first-activity launch alternatives by language.
  `TincanActivity.getExtensions()` exposes optional text values declared using the
  [eLearnKit extension convention](https://github.com/elearnkit/elearning-parser-spec/blob/18a0cb26541ab2b2a072f55dd43adff56cfa0acd/specification/contract.md).

Both SCORM editions load external metadata even when resource file checks are disabled (the
default). Enable checks with `-Delearning.parser.validateFileExists=true`. A file without an
`href` is marked as missing when checks are enabled.

## Usage

### Parse modules from different storage options

```java
// ZIP archives
try(ZipFileAccess zip = new ZipFileAccess("module.zip")) {
  ModuleMetadata<?> metadata = new DefaultModuleParserFactory(zip).parseModule();
}

// Extracted directories
try(LocalFileAccess local = new LocalFileAccess("/path/to/folder")) {
   ModuleMetadata<?> metadata = new DefaultModuleParserFactory(local).parseModule();
}

// AWS S3 (SDK v2)
S3FileAccessV2 s3 = new S3FileAccessV2(s3Client, "bucket", "prefix/");
ModuleMetadata<?> metadata = new DefaultModuleParserFactory(s3).parseModule();
```

Available `FileAccess` implementations include `LocalFileAccess`, `ZipFileAccess`, `S3FileAccessV1`,
`S3FileAccessV2`, `ClasspathFileAccess`, `InMemoryFileAccess`, and `CachedFileAccess`. You can also
implement `FileAccess` for custom backends.

### Work with metadata

```java
ModuleMetadata<?> metadata = factory.parseModule();
System.out.println(metadata.getTitle());
System.out.println(metadata.getDuration());
System.out.println(metadata.getSizeOnDisk());

switch(metadata.getModuleType()) {
    case SCORM_2004 -> {
       Scorm2004Metadata scorm = (Scorm2004Metadata) metadata;
       scorm.getActivityDeliveryControls().forEach((id, controls) -> {
          // Inspect sequencing and navigation controls
       });
    }
    case AICC -> {
       AiccMetadata aicc = (AiccMetadata) metadata;
       System.out.println(aicc.getPrerequisitesGraph());
    }
    case CMI5 ->{
       Cmi5Metadata cmi5 = (Cmi5Metadata) metadata;
       cmi5.getAuDetails().forEach((auId, details) -> System.out.println(details.get("url")));
       cmi5.getEntitlementKeys().forEach((auId, key) -> System.out.println(key));
       cmi5.getAssignableUnitContextTemplates().forEach((auId, template) -> {
          // Merge with cmi5.getCourseContextTemplate() when building LMS.LaunchData
       });
    }
    case SCORM_12 ->{
       Scorm12Metadata scorm12 = (Scorm12Metadata) metadata;
       System.out.println(scorm12.getMasteryScores());
    }
    case XAPI ->{
       XapiMetadata xapi = (XapiMetadata) metadata;
       System.out.println(xapi.getLaunchActivityId());
       System.out.println(xapi.getLaunchActivityUrl());
       System.out.println(xapi.getActivityType());
       System.out.println(xapi.getLocalizedNames());
    }
}
```

For cmi5, `LMS.LaunchData` and learner preferences are runtime xAPI State/Profile documents, not
Course Structure manifest elements. This parser exposes the manifest inputs needed to construct
`LMS.LaunchData` (`launchParameters`, `masteryScore`, `moveOn`, `launchMethod`,
`entitlementKey`, and optional scoped `contextTemplate` extension data), but it does not construct
or parse runtime State/Profile documents. TinCan manifests do not define package-level completion
defaults comparable to cmi5 `moveOn` or `masteryScore`; completion/pass/fail is determined from
runtime xAPI statements.

### Enhanced metadata features

All metadata objects now provide additional helper methods for better LMS integration:

```java
ModuleMetadata<?> metadata = factory.parseModule();

// Check if module has multiple launchable units (affects navigation UI)
boolean hasMultipleUnits = metadata.hasMultipleLaunchableUnits();

// Get the manifest filename
String manifestFile = metadata.getManifestFile();

// Module type and edition information
ModuleType type = metadata.getModuleType();
ModuleEditionType edition = metadata.getModuleEditionType();
```

The `hasMultipleLaunchableUnits()` method is particularly useful for LMS player configuration, as it
indicates whether navigation controls and table of contents should be displayed:

- **SCORM 1.2**: Multiple resources with `scormType="sco"`
- **SCORM 2004**: Multiple items in organization
- **AICC**: Multiple assignable units
- **cmi5/xAPI**: Always `false` (single AU/activity)

### Performance optimization

Use `CachedFileAccess` to cache file reads and improve performance when parsing modules repeatedly:

```java
try(ZipFileAccess zip = new ZipFileAccess("module.zip")){
   CachedFileAccess cached = new CachedFileAccess(zip);
   ModuleMetadata<?> metadata = new DefaultModuleParserFactory(cached).parseModule();

   // Subsequent operations will use cached data
   Map<String, Object> stats = cached.getCacheStatistics();
   System.out.println("Cache hit ratio: "+stats.get("hitRatio"));
}
```

### Extend detection and parsing

Register additional detection plugins or parsers without touching the core pipeline:

```java
ModuleTypeDetector detector = new DefaultModuleTypeDetector(fileAccess);
detector.registerPlugin(new ModuleTypeDetectorPlugin() {
   @Override public int getPriority () {
      return 100;
   }

   @Override public ModuleType detect (FileAccess access){
      return access.fileExists("custom-manifest.xml") ? ModuleType.CUSTOM : null;
   }
});

DefaultModuleParserFactory factory = new DefaultModuleParserFactory(fileAccess, detector);
factory.registerParser(ModuleType.CUSTOM, CustomModuleParser::new);
```

## Validation and error handling

- Exceptions are typed to help you distinguish detection, manifest, and parsing failures.
- SCORM 2004 XSD validation is disabled by default. Enable it via the system property
  `elearning.parser.scorm2004.validateXsd=true` or the environment variable
  `ELEARNING_SCORM2004_VALIDATE_XSD=true`.
- Use `CachedFileAccess` to de-duplicate I/O when the same module is parsed repeatedly.

## Development

Use the Maven wrapper to build and test:

```bash
./mvnw clean compile
./mvnw test
./mvnw verify
./mvnw test jacoco:report
```

Guidelines:

- Requires Java 17+
- Follows the repository `.editorconfig` (2-space indentation, 100-character lines)
- Tests use JUnit 5 and jqwik; integration fixtures live under `src/test/resources/modules`
- Pull requests should include updated tests and pass CI

### Cross-language conformance

The shared specification defines the expected JSON for each test case.
For protocol 4, the adapter serializes the entire default `parseAndValidate()`
result, including nested manifests,
derived metadata, validation messages and suggested fixes. A change to the
serialized result requires explicit review of the corresponding full records
in the specification. Preserve protocol 3 checks for convenience getters
excluded from Jackson serialization.

The adapter registers Jackson's `JavaTimeModule`, disables
`WRITE_DATES_AS_TIMESTAMPS` and `STRIP_TRAILING_BIGDECIMAL_ZEROES`, and enables
`WRITE_PROPERTIES_SORTED` on the JSON tree. This gives stable object order across
JVM launches while retaining array order and decimal scale. A plain application
`ObjectMapper` can produce a different byte sequence. A fatal parse returns its
error category and the complete validation result when available.

The test-only Java adapter runs the shared [elearning-parser-spec](https://github.com/elearnkit/elearning-parser-spec)
cases against directories and ZIPs using the default parser settings. With Java 17+ and
Python 3.11+ on Linux or macOS, run these commands from the project root.

```bash
git clone https://github.com/elearnkit/elearning-parser-spec.git ../elearning-parser-spec
spec_sha=$(sed -n 's/.*uses: elearnkit\/elearning-parser-spec@\([a-f0-9]*\).*/\1/p' .github/workflows/parser-spec.yml)
git -C ../elearning-parser-spec checkout --detach "$spec_sha"
python3 -m venv ../elearning-parser-spec/.venv
source ../elearning-parser-spec/.venv/bin/activate
python3 -m pip install -r ../elearning-parser-spec/requirements.txt
./scripts/check-parser-spec.sh ../elearning-parser-spec
```

[The workflow](.github/workflows/parser-spec.yml) pins the specification by commit.
Review proposed pin updates against the [change history](https://github.com/elearnkit/elearning-parser-spec/blob/main/CHANGELOG.md)
and the per-format results in the job summary. Normal Maven builds remain independent
of Python and the external specification.

### Local batch comparison

Run the standalone test-classpath runner from the project root on Linux or macOS.
It recursively processes ZIP files and writes one row per archive.

```bash
out=$(mktemp -d)
./mvnw test-compile dependency:build-classpath -Dmdep.outputFile="$out/cp"
java -Xmx6g -cp "target/test-classes:target/classes:$(cat "$out/cp")" \
  dev.jcputney.elearning.parser.ModuleBatchRunner \
  --mode local --local-dir "$HOME/SCORM Modules" --concurrency 4 \
  --output csv --output-file "$out/modules.csv"
```

The runner exits with status 1 if any archive fails. Compare rows by `LOCATION` because workers
can finish in different orders. Check `JSON PARSED` separately. A successful parse can still
have a metadata mismatch after JSON serialization and deserialization.

## Acknowledgments

- Advanced Distributed Learning (ADL) for SCORM and cmi5 specifications
- Aviation Industry CBT Committee (AICC) for the AICC standard
- IMS Global Learning Consortium for content packaging guidance

## License

This project is licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) and
[NOTICE](NOTICE) for full details.

Versions 0.4.x and earlier were released under the GNU Lesser General Public License v3.0. Those
releases remain available under their original LGPL-3.0 terms via Maven Central; relicensing applies
to version 1.0.0 and later.

## Trademarks

Java is a registered trademark of Oracle and/or its affiliates.
Oracle does not sponsor or endorse this independent project.

[build-badge]: https://github.com/elearnkit/elearning-parser-java/actions/workflows/snapshot.yml/badge.svg?branch=main

[build-link]: https://github.com/elearnkit/elearning-parser-java/actions/workflows/snapshot.yml

[coverage-badge]: https://img.shields.io/badge/coverage-JaCoCo%20reports-blue

[coverage-link]: https://github.com/elearnkit/elearning-parser-java/actions/workflows/snapshot.yml?query=branch%3Amain+event%3Apush

[license-badge]: https://img.shields.io/badge/license-Apache%202.0-blue.svg

[license-link]: https://opensource.org/license/apache-2-0

[maven-badge]: https://img.shields.io/maven-central/v/dev.jcputney/elearning-module-parser

[maven-link]: https://search.maven.org/search?q=g:dev.jcputney%20a:elearning-module-parser

[java-badge]: https://img.shields.io/badge/java-17%2B-blue.svg

[java-link]: https://adoptium.net/

## Maintainer release

Update the POM version, SCM tag, installation examples and issue template in a release PR.
After checks and review, tag its merge commit with the matching `vX.Y.Z` and run
**Release** on that tag. Verify Maven Central and the GitHub release before opening
the next snapshot PR with the SCM tag reset to `HEAD`.
