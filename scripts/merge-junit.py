#!/usr/bin/env python3
"""Merge sharded Surefire XML into one markdown summary."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

src = Path(sys.argv[1])
dest = Path(sys.argv[2] if len(sys.argv) > 2 else "docs/e2e-merged-results.md")
passed = failed = skipped = 0
rows = []
for path in sorted(src.rglob("TEST-*.xml")):
    tree = ET.parse(path)
    suite = tree.getroot()
    for case in suite.findall("testcase"):
        status = "passed"
        if case.find("failure") is not None or case.find("error") is not None:
            status = "failed"
            failed += 1
        elif case.find("skipped") is not None:
            status = "skipped"
            skipped += 1
        else:
            passed += 1
        flakes = len(case.findall("flakyFailure") + case.findall("rerunFailure"))
        rows.append((case.get("classname"), case.get("name"), status, case.get("time", "0"), flakes))
lines = [
    "# Merged e2e JUnit results",
    "",
    f"Totals: {passed} passed, {failed} failed, {skipped} skipped, {passed + failed + skipped} tests",
    "",
    "| Test | Status | Time (s) | Reruns |",
    "| --- | --- | ---: | ---: |",
]
for classname, name, status, time, flakes in rows:
    lines.append(f"| `{classname}#{name}` | {status} | {time} | {flakes} |")
dest.parent.mkdir(parents=True, exist_ok=True)
dest.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(dest)
