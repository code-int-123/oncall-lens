#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

CASES="${1:-$ROOT/benchmark/cases.json}"
OUT="${2:-$ROOT/benchmark/results.json}"

if [[ ! -f "$ROOT/target/oncall-lens.jar" ]]; then
  ./scripts/install-modules.sh
  mvn -B -DskipTests package
fi

mkdir -p "$ROOT/benchmark" "$(dirname "$OUT")"
java -jar "$ROOT/target/oncall-lens.jar" --benchmark --benchmark-cases "$CASES" --demo > "$OUT"
echo "Wrote deterministic oncall-lens results to $OUT"

if [[ $# -eq 0 ]]; then
  for SET in realistic-dev realistic-holdout; do
    java -jar "$ROOT/target/oncall-lens.jar" --benchmark --benchmark-cases "$ROOT/benchmark/$SET.json" --demo \
      > "$ROOT/benchmark/$SET-results.json"
    echo "Wrote $SET results"
  done
fi

HOLMES_OUT="${3:-$ROOT/benchmark/holmes-results.json}"
MODEL="${HOLMES_MODEL:-${ONCALL_LENS_LLM_MODEL:-gpt-4.1}}"
KEY="${HOLMES_API_KEY:-${OPENAI_API_KEY:-${XAI_API_KEY:-}}}"

holmes_ask() {
  local prompt="$1"
  if command -v holmes >/dev/null 2>&1; then
    holmes ask "$prompt" --model "$MODEL" --no-interactive
  elif [[ -n "${HOLMES_IMAGE:-}" ]] && command -v docker >/dev/null 2>&1; then
    docker run --rm \
      -e OPENAI_API_KEY="${OPENAI_API_KEY:-}" \
      -e XAI_API_KEY="${XAI_API_KEY:-}" \
      -e HOLMES_API_KEY="${HOLMES_API_KEY:-}" \
      "$HOLMES_IMAGE" ask "$prompt" --model "$MODEL" --no-interactive
  else
    return 1
  fi
}

if [[ -n "$KEY" ]] && { command -v holmes >/dev/null 2>&1 || [[ -n "${HOLMES_IMAGE:-}" ]]; }; then
  python3 - "$CASES" "$HOLMES_OUT" "$MODEL" <<'PY'
import json, os, subprocess, sys
cases_path, out_path, model = sys.argv[1], sys.argv[2], sys.argv[3]
cases = json.load(open(cases_path))
rows = []
named = 0
for case in cases:
    prompt = (
        "This is an invented incident for an open RCA benchmark. "
        "Name the most likely root cause in one short phrase. "
        f"Service: {case.get('service','')}. Title: {case.get('title','')}. "
        f"Log: {' | '.join([case.get('log','')] * bool(case.get('log')) + case.get('logs', []))}. Change: {case.get('change','')}. "
        f"Ticket: {case.get('ticket','')}. Chat: {case.get('chat','')}."
    )
    env = os.environ.copy()
    try:
        if subprocess.call(["bash", "-lc", "command -v holmes >/dev/null"]) == 0:
            proc = subprocess.run(
                ["holmes", "ask", prompt, "--model", model, "--no-interactive"],
                check=False, capture_output=True, text=True, timeout=180)
        else:
            image = os.environ["HOLMES_IMAGE"]
            proc = subprocess.run(
                ["docker", "run", "--rm",
                 "-e", "OPENAI_API_KEY", "-e", "XAI_API_KEY", "-e", "HOLMES_API_KEY",
                 image, "ask", prompt, "--model", model, "--no-interactive"],
                check=False, capture_output=True, text=True, timeout=180)
        answer = (proc.stdout or "") + "\n" + (proc.stderr or "")
        needle = case.get("needle", "")
        hit = needle.lower() in answer.lower() if needle.lower() != "unknown" else "unknown" in answer.lower()
        if hit:
            named += 1
        rows.append({
            "id": case["id"],
            "holmesGpt": answer.strip()[:500],
            "namedCause": hit,
            "exitCode": proc.returncode,
        })
    except Exception as exc:
        rows.append({"id": case["id"], "holmesGpt": "pending", "error": str(exc), "namedCause": False})
pending = any(row.get("holmesGpt") == "pending" for row in rows)
json.dump({
    "holmesGpt": "pending" if pending else "scored",
    "model": model,
    "cases": len(rows),
    "named": named,
    "rows": rows,
}, open(out_path, "w"), indent=2)
print(f"Wrote HolmesGPT results to {out_path}")
PY
else
  cat > "$HOLMES_OUT" <<EOF
{
  "holmesGpt": "pending",
  "model": "$MODEL",
  "reason": "No HolmesGPT CLI/container and live LLM key were available. Columns stay pending rather than invented."
}
EOF
  echo "HolmesGPT columns remain pending. See docs/benchmark.md."
fi
