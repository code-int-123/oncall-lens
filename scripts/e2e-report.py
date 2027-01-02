#!/usr/bin/env python3
"""Turn Surefire XML into docs/e2e-results.md and an HTML report."""
from __future__ import annotations

import argparse
import datetime as dt
import html
import os
import platform
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPORTS = ROOT / "e2e" / "target" / "surefire-reports"
WORK = ROOT / "e2e" / "target" / "e2e-work"
HTML_DIR = ROOT / "e2e" / "target" / "e2e-report"


def git(args: list[str]) -> str:
    try:
        return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()
    except Exception:
        return "unknown"


def parse_suites() -> list[dict]:
    suites = []
    if not REPORTS.exists():
        return suites
    for path in sorted(REPORTS.glob("TEST-*.xml")):
        tree = ET.parse(path)
        root = tree.getroot()
        cases = []
        for case in root.findall("testcase"):
            status = "passed"
            detail = ""
            if case.find("failure") is not None:
                status = "failed"
                detail = (case.find("failure").get("message") or "")[:300]
            elif case.find("error") is not None:
                status = "error"
                detail = (case.find("error").get("message") or "")[:300]
            elif case.find("skipped") is not None:
                status = "skipped"
            cases.append(
                {
                    "name": case.get("name"),
                    "classname": case.get("classname"),
                    "time": float(case.get("time") or 0),
                    "status": status,
                    "detail": detail,
                }
            )
        suites.append(
            {
                "name": root.get("name"),
                "tests": int(root.get("tests") or 0),
                "failures": int(root.get("failures") or 0),
                "errors": int(root.get("errors") or 0),
                "skipped": int(root.get("skipped") or 0),
                "time": float(root.get("time") or 0),
                "cases": cases,
            }
        )
    return suites


AREAS = {
    "StdioMcpE2eTest": "stdio MCP",
    "HttpMcpE2eTest": "HTTP MCP / OIDC",
    "KubernetesE2eTest": "Kubernetes",
    "GoldenReportE2eTest": "golden report",
    "ScenarioLibraryE2eTest": "scenario library",
    "Scenario2E2eTest": "scenario2",
    "Scenario2GapsE2eTest": "scenario2",
    "Scenario3E2eTest": "scenario3",
    "Scenario4E2eTest": "scenario4",
    "Scenario4GameDayE2eTest": "scenario4 game day",
    "Scenario4NightlyE2eTest": "scenario4 nightly",
    "Scenario5E2eTest": "scenario5",
    "Scenario6E2eTest": "scenario6",
    "V060E2eTest": "v0.6 console bot postmortem",
    "VendorOpenApiContractE2eTest": "scenario2 contracts",
    "NightlySoakE2eTest": "nightly",
    "ScenarioSecurityE2eTest": "scenario security",
    "ConnectorWireMockE2eTest": "connector WireMock",
    "ChangeSourceWireMockE2eTest": "change-source WireMock",
    "EmbeddingWireMockE2eTest": "embedding WireMock",
    "OllamaE2eTest": "Ollama embeddings",
    "IsolatedBackendsE2eTest": "isolated backends",
    "PluginE2eTest": "plugins",
    "SecurityMatrixE2eTest": "security matrix",
    "KeycloakExtrasE2eTest": "Keycloak extras",
    "ConfigErrorE2eTest": "config errors",
    "DemoToolsE2eTest": "MCP tools",
    "ConcurrencyE2eTest": "concurrency",
    "PostgresAuditE2eTest": "Postgres audit",
    "ResilienceE2eTest": "resilience",
}


def area_for(classname: str) -> str:
    short = (classname or "").rsplit(".", 1)[-1]
    return AREAS.get(short, short or "other")


def sample_report() -> str:
    md = WORK / "sample-incident-report.md"
    if md.exists():
        text = md.read_text(encoding="utf-8").strip()
        if text.startswith("{"):
            try:
                import json
                parsed = json.loads(text)
                if isinstance(parsed, dict) and parsed.get("body"):
                    text = str(parsed["body"])
            except Exception:
                pass
        return text[:12000]
    return "_No sample incident report was captured in this run._"


def write_markdown(suites: list[dict], runtime: int, exit_code: int) -> None:
    total = sum(s["tests"] for s in suites)
    failures = sum(s["failures"] + s["errors"] for s in suites)
    skipped = sum(s["skipped"] for s in suites)
    passed = total - failures - skipped
    areas: dict[str, dict[str, int]] = {}
    for suite in suites:
        for case in suite["cases"]:
            area = area_for(case["classname"] or suite["name"] or "")
            bucket = areas.setdefault(area, {"passed": 0, "failed": 0, "skipped": 0})
            if case["status"] == "passed":
                bucket["passed"] += 1
            elif case["status"] == "skipped":
                bucket["skipped"] += 1
            else:
                bucket["failed"] += 1

    lines = [
        "# oncall-lens e2e results",
        "",
        f"- Date: {dt.datetime.now(dt.timezone.utc).strftime('%Y-%m-%d %H:%M UTC')}",
        f"- Commit: `{git(['rev-parse', 'HEAD'])}`",
        f"- Branch: `{git(['rev-parse', '--abbrev-ref', 'HEAD'])}`",
        f"- Environment: {platform.system()} {platform.release()}, "
        + subprocess.check_output(["java", "-version"], stderr=subprocess.STDOUT, text=True).splitlines()[0],
        f"- Runtime: {runtime}s",
        f"- Result: {'PASS' if exit_code == 0 and failures == 0 else 'FAIL'}",
        f"- Totals: {passed} passed, {failures} failed, {skipped} skipped, {total} tests",
        "",
        "## Per-area results",
        "",
        "| Area | Passed | Failed | Skipped |",
        "| --- | ---: | ---: | ---: |",
    ]
    for area, counts in areas.items():
        lines.append(f"| {area} | {counts['passed']} | {counts['failed']} | {counts['skipped']} |")
    lines += ["", "## Cases", "", "| Test | Status | Time (s) |", "| --- | --- | ---: |"]
    for suite in suites:
        for case in suite["cases"]:
            lines.append(f"| `{case['classname']}#{case['name']}` | {case['status']} | {case['time']:.2f} |")
            if case["detail"]:
                lines.append(f"| | {case['detail'].replace('|', '/')} | |")
    lines += ["", "## Sample generated incident report", "", "```markdown", sample_report().rstrip(), "```", ""]
    lines += rca_table()
    bugs = ROOT / "docs" / "bugs-found-by-tests.md"
    if bugs.exists():
        lines += ["", bugs.read_text(encoding="utf-8").strip(), ""]
    coverage = coverage_table()
    if coverage:
        lines += ["", coverage, ""]
    (ROOT / "docs" / "e2e-results.md").write_text("\n".join(lines), encoding="utf-8")


def rca_table() -> list[str]:
    import json
    rows = []
    for name in ("rca-accuracy.json", "rca-accuracy-s6.json"):
        path = ROOT / "e2e" / "target" / name
        if path.exists():
            rows.extend(json.loads(path.read_text(encoding="utf-8")))
    if not rows:
        return []
    named = sum(1 for row in rows if row.get("namedCause"))
    unknown = sum(1 for row in rows if row.get("unknown"))
    lines = [
        "",
        "## RCA accuracy",
        "",
        f"Named the seeded cause in {named} of {len(rows)} scored cases. "
        f"{unknown} case(s) correctly stayed unknown.",
        "",
        "| Scenario | Expected | Named cause | Unknown | Blast radius | Similar incident |",
        "| --- | --- | --- | --- | --- | --- |",
    ]
    for row in rows:
        lines.append(
            f"| `{row.get('id')}` {row.get('title')} | {row.get('needle')} | "
            f"{'yes' if row.get('namedCause') else 'no'} | "
            f"{'yes' if row.get('unknown') else 'no'} | "
            f"{'yes' if row.get('blastRadius') else 'no'} | "
            f"{'yes' if row.get('similarIncident') else 'no'} |"
        )
    return lines


def coverage_table() -> str:
    csv_path = ROOT / "target" / "site" / "jacoco" / "jacoco.csv"
    if not csv_path.exists():
        return ""
    import csv
    from collections import defaultdict
    rows = list(csv.DictReader(csv_path.open()))
    packages: dict[str, list[int]] = defaultdict(lambda: [0, 0, 0, 0])
    total = [0, 0, 0, 0]
    for row in rows:
        values = [int(row[key]) for key in (
            "INSTRUCTION_MISSED", "INSTRUCTION_COVERED", "BRANCH_MISSED", "BRANCH_COVERED")]
        for i, value in enumerate(values):
            packages[row["PACKAGE"]][i] += value
            total[i] += value

    def pct(covered: int, missed: int) -> float:
        whole = covered + missed
        return 100.0 * covered / whole if whole else 100.0

    lines = [
        "## Coverage",
        "",
        "Unit-test JaCoCo, measured on the main module after `mvn test`. No classes are excluded from the report.",
        "",
        "| Scope | Instructions | Branches |",
        "| --- | ---: | ---: |",
        f"| Overall | {pct(total[1], total[0]):.1f}% | {pct(total[3], total[2]):.1f}% |",
    ]
    for name, values in sorted(packages.items()):
        lines.append(f"| {name} | {pct(values[1], values[0]):.1f}% | {pct(values[3], values[2]):.1f}% |")
    return "\n".join(lines)


def write_html(suites: list[dict], runtime: int, exit_code: int) -> None:
    HTML_DIR.mkdir(parents=True, exist_ok=True)
    rows = []
    for suite in suites:
        for case in suite["cases"]:
            color = {"passed": "#0a7", "failed": "#c33", "error": "#c33", "skipped": "#a80"}[case["status"]]
            rows.append(
                "<tr>"
                f"<td>{html.escape(case['classname'] or '')}</td>"
                f"<td>{html.escape(case['name'] or '')}</td>"
                f"<td style='color:{color}'>{html.escape(case['status'])}</td>"
                f"<td>{case['time']:.2f}</td>"
                f"<td>{html.escape(case['detail'])}</td>"
                "</tr>"
            )
    total = sum(s["tests"] for s in suites)
    failures = sum(s["failures"] + s["errors"] for s in suites)
    page = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>oncall-lens e2e report</title>
<style>
body {{ font-family: sans-serif; margin: 2rem; }}
table {{ border-collapse: collapse; width: 100%; }}
th, td {{ border: 1px solid #ccc; padding: 0.4rem 0.6rem; text-align: left; }}
th {{ background: #f4f4f4; }}
</style></head><body>
<h1>oncall-lens e2e report</h1>
<p>Commit {html.escape(git(['rev-parse', '--short', 'HEAD']))} · runtime {runtime}s ·
{"PASS" if exit_code == 0 and failures == 0 else "FAIL"} · {total} tests, {failures} failed</p>
<table><thead><tr><th>Class</th><th>Test</th><th>Status</th><th>Time (s)</th><th>Detail</th></tr></thead>
<tbody>
{''.join(rows)}
</tbody></table>
<h2>Sample incident report</h2>
<pre>{html.escape(sample_report())}</pre>
</body></html>
"""
    (HTML_DIR / "index.html").write_text(page, encoding="utf-8")
    (HTML_DIR / "junit-summary.txt").write_text(
        f"tests={total} failures={failures} runtime={runtime}s exit={exit_code}\n", encoding="utf-8"
    )


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--runtime-seconds", type=int, default=0)
    parser.add_argument("--exit-code", type=int, default=0)
    args = parser.parse_args()
    suites = parse_suites()
    write_markdown(suites, args.runtime_seconds, args.exit_code)
    write_html(suites, args.runtime_seconds, args.exit_code)
    print(f"Wrote {ROOT / 'docs' / 'e2e-results.md'} and {HTML_DIR / 'index.html'}")


if __name__ == "__main__":
    main()
