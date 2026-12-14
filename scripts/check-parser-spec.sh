#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 /path/to/elearning-parser-spec" >&2
  exit 2
fi
spec=$(cd "$1" && pwd)
cd "$(dirname "$0")/.."
./mvnw -B -ntp test-compile dependency:build-classpath -Dmdep.outputFile=target/spec-classpath
classpath="target/test-classes:target/classes:$(cat target/spec-classpath)"
python3 "$spec/runner/run.py" -- java -cp "$classpath" \
  dev.jcputney.elearning.parser.conformance.ParserSpecAdapter
