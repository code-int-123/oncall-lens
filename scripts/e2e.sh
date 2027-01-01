#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

MODE="${1:-all}"
SKIP_K8S="${E2E_SKIP_K8S:-0}"

need() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "Missing required command: $1" >&2
    exit 1
  }
}

need java
need mvn
need docker

if ! docker info >/dev/null 2>&1; then
  echo "Docker is installed but the daemon is not reachable." >&2
  exit 1
fi

# Docker Engine 29 requires API >= 1.44. Older docker-java clients default to 1.32.
export DOCKER_API_VERSION="${DOCKER_API_VERSION:-1.44}"

echo "Installing connector API and building oncall-lens jar"
mvn -B -f connector-api/pom.xml install -DskipTests
mvn -B -f examples/sample-connector/pom.xml -DskipTests package
mvn -B -DskipTests package

MVN_ARGS=(-B -f e2e/pom.xml test)
case "$MODE" in
  all)
    if [[ "$SKIP_K8S" == "1" ]]; then
      MVN_ARGS+=(-De2e.excludedGroups=k8s)
    fi
    ;;
  stdio)
    MVN_ARGS+=(-De2e.groups=stdio)
    ;;
  http)
    MVN_ARGS+=(-De2e.groups=http)
    ;;
  oauth)
    MVN_ARGS+=(-De2e.groups=oauth)
    ;;
  k8s)
    MVN_ARGS+=(-De2e.groups=k8s)
    ;;
  stack)
    MVN_ARGS+=(-De2e.groups=stack)
    ;;
  scenario|wiremock|tools|plugins|backends|embeddings|config|concurrency|postgres|resilience|golden|security|ollama)
    MVN_ARGS+=(-De2e.groups="$MODE")
    ;;
  compose)
    docker compose -f e2e/docker-compose.yml up -d
    echo "Compose stack is up for manual exploration. Tests still start their own Testcontainers."
    exit 0
    ;;
  *)
    echo "Usage: scripts/e2e.sh [all|stdio|http|oauth|k8s|stack|scenario|wiremock|tools|plugins|backends|embeddings|config|concurrency|postgres|resilience|golden|security|ollama|compose]" >&2
    exit 1
    ;;
esac

rm -rf "$ROOT/e2e/target/surefire-reports"
echo "Running e2e suite: ${MVN_ARGS[*]}"
START="$(date +%s)"
set +e
mvn "${MVN_ARGS[@]}"
STATUS=$?
set -e
END="$(date +%s)"
RUNTIME="$((END - START))"

python3 "$ROOT/scripts/e2e-report.py" --runtime-seconds "$RUNTIME" --exit-code "$STATUS"
exit "$STATUS"
