#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classpath="target/test-classes:target/classes:$(cat target/spec-classpath)"
exec java -cp "$classpath" \
  dev.jcputney.elearning.parser.conformance.ParserSpecAdapter
