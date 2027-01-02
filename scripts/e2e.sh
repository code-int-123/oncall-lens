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

echo "Installing connector API, testkit, and sample connector, then building oncall-lens jar"
chmod +x "$ROOT/scripts/install-modules.sh"
"$ROOT/scripts/install-modules.sh"
MVN=(mvn -B)
if [[ -n "${MAVEN_REPO_LOCAL:-}" ]]; then
  MVN+=(-Dmaven.repo.local="$MAVEN_REPO_LOCAL")
fi
"${MVN[@]}" -DskipTests package

MAVEN_REPO="${MAVEN_REPO_LOCAL:-$HOME/.m2/repository}"
JACOCO_AGENT="${MAVEN_REPO}/org/jacoco/org.jacoco.agent/0.8.12/org.jacoco.agent-0.8.12-runtime.jar"
if [[ -f "$JACOCO_AGENT" ]]; then
  export ONCALL_LENS_JACOCO_AGENT="$JACOCO_AGENT"
  export ONCALL_LENS_JACOCO_DEST="$ROOT/e2e/target/jacoco-e2e.exec"
  rm -f "$ONCALL_LENS_JACOCO_DEST"
fi

MVN_ARGS=(-B -f e2e/pom.xml test)
if [[ -n "${MAVEN_REPO_LOCAL:-}" ]]; then
  MVN_ARGS+=(-Dmaven.repo.local="$MAVEN_REPO_LOCAL")
fi
case "$MODE" in
  all)
    if [[ "$SKIP_K8S" == "1" ]]; then
      MVN_ARGS+=(-De2e.excludedGroups=nightly,k8s)
    else
      MVN_ARGS+=(-De2e.excludedGroups=nightly)
    fi
    ;;
  nightly)
    MVN_ARGS+=(-De2e.groups=nightly -De2e.excludedGroups=)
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
  scenario|scenario2|scenario3|scenario4|scenario5|scenario6|v060|wiremock|tools|plugins|backends|embeddings|config|concurrency|postgres|resilience|golden|security|ollama)
    MVN_ARGS+=(-De2e.groups="$MODE" -De2e.excludedGroups=nightly)
    ;;
  compose)
    docker compose -f e2e/docker-compose.yml up -d
    echo "Compose stack is up for manual exploration. Tests still start their own Testcontainers."
    exit 0
    ;;
  *)
    echo "Usage: scripts/e2e.sh [all|stdio|http|oauth|k8s|stack|scenario|scenario2|scenario3|scenario4|scenario5|scenario6|v060|nightly|wiremock|tools|plugins|backends|embeddings|config|concurrency|postgres|resilience|golden|security|ollama|compose]" >&2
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

python3 "$ROOT/scripts/regroup-junit.py" "$ROOT/e2e/target/surefire-reports"
python3 "$ROOT/scripts/e2e-report.py" --runtime-seconds "$RUNTIME" --exit-code "$STATUS"
if [[ -f "$ROOT/e2e/target/jacoco-e2e.exec" ]]; then
  python3 "$ROOT/scripts/merge-jacoco.py" "$ROOT/target/jacoco.exec" "$ROOT/e2e/target/jacoco-e2e.exec" \
    "$ROOT/e2e/target/jacoco-merged.exec" || true
fi
if [[ "$STATUS" -eq 0 ]]; then
  python3 - "$ROOT" <<'PY'
import pathlib, sys
root = pathlib.Path(sys.argv[1])
secrets = ["fake-secret-scenario2-9f3a", "pd-secret-token"]
hits = []
for folder in [root / "e2e" / "target" / "surefire-reports", root / "target" / "surefire-reports"]:
    if not folder.exists():
        continue
    for path in folder.rglob("*"):
        if not path.is_file():
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for secret in secrets:
            if secret in text:
                hits.append(f"{path}: {secret}")
if hits:
    print("Seeded secret appeared in test logs:")
    print("\n".join(hits))
    sys.exit(1)
PY
fi
exit "$STATUS"
