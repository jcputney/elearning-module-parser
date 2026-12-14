# Release checks

Run the Release workflow manually on main. Maven publishes Central artifacts from the
release checkout. Keep the checkout in the default `target/checkout` directory.
The workflow passes the deployed JAR and both CycloneDX files to a separate job for
verification and attestation. The GitHub release includes the JSON and XML SBOMs and
SHA256SUMS, including the checksum of the Central JAR.

For a release with a failed attestation or asset upload, first confirm the Central version
and Git tag. Re-run only the failed downstream jobs while the original release-input
artifact is available. Never rerun a successful Central publish. If the original files
are missing, recover the exact published bytes before attempting a repair.

## Repository and publishing identities

The source and GitHub Packages repository is [elearnkit/elearning-parser-java](https://github.com/elearnkit/elearning-parser-java).
Keep the Maven coordinates `dev.jcputney:elearning-module-parser` and the Java package
namespace unchanged. GitHub Packages receives snapshots from main. The manual Release
workflow publishes to Maven Central.

Before the first Central release under eLearnKit, confirm that the release identity can
push the release tag, version commits and documentation updates under the current main
branch protections. Check access to the existing Central namespace and signing identity.
Keep the custom CodeQL workflow enabled.
