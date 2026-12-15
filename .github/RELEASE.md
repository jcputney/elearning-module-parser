# Release checks

Open a release PR that sets the POM version to X.Y.Z and its SCM tag to vX.Y.Z.
Update the README dependency examples and bug report template in the same PR.
After CI and review pass, merge and push a signed vX.Y.Z tag on the merge commit.
Run the Release workflow manually on that tag. It checks main ancestry and the
POM version, then deploys to Central using the Maven wrapper and central profile.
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

The maintainer needs permission to push release tags. The workflow needs the existing
Central namespace credentials and signing identity. Keep the custom CodeQL workflow enabled.

After verifying Maven Central and GitHub release assets, merge a follow-up PR
setting the next development version with a `-SNAPSHOT` suffix and the SCM tag to
`HEAD`. Keep the documentation pinned to the released version.
