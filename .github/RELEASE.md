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

Before transferring the repository, confirm the new repository URL in the POM's SCM
and distribution settings, Central namespace access, the release identity's repository
access, and main branch protections. Preserve the existing Maven coordinates. Apply the
eLearnKit security configuration for custom CodeQL workflows after transfer.
