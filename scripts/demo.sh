#!/usr/bin/env bash
set -euo pipefail

JAR="${1:-target/oncall-lens.jar}"

if [[ ! -f "$JAR" ]]; then
  echo "Missing $JAR. Run: ./scripts/install-modules.sh && mvn -q -DskipTests package" >&2
  exit 1
fi

run_tool() {
  local tool="$1"
  local args="$2"
  echo
  echo "== $tool =="
  npx --yes @modelcontextprotocol/inspector --cli \
    java -jar "$JAR" --demo \
    --method tools/call --tool-name "$tool" \
    --tool-args-json "$args"
}

run_tool list_active_alerts '{"service":"checkout-api"}'
run_tool correlate_incident '{"service":"checkout-api","incidentId":"INC-4821","channel":"inc-4821"}'
run_tool suggest_root_causes '{"service":"checkout-api","incidentId":"INC-4821"}'
run_tool lookup_cmdb_ci '{"query":"checkout-api"}'
run_tool generate_incident_report '{"incidentId":"INC-4821","service":"checkout-api","channel":"inc-4821","format":"markdown"}'
