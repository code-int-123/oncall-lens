#!/usr/bin/env bash
# Install unpublished modules into the local Maven repository.
# connector-api and connector-testkit are not on Maven Central.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

MVN=(mvn -B)
if [[ -n "${MAVEN_REPO_LOCAL:-}" ]]; then
  MVN+=(-Dmaven.repo.local="$MAVEN_REPO_LOCAL")
fi

"${MVN[@]}" -f connector-api/pom.xml install -DskipTests
"${MVN[@]}" -f connector-testkit/pom.xml install -DskipTests
"${MVN[@]}" -f examples/sample-connector/pom.xml -DskipTests package
