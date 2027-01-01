#!/usr/bin/env python3
"""Print Surefire reruns. Flaky passes stay visible; they are not treated as clean passes."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(sys.argv[1] if len(sys.argv) > 1 else "target/surefire-reports")
flakes = []
if root.exists():
    for path in sorted(root.glob("TEST-*.xml")):
        tree = ET.parse(path)
        for case in tree.findall("testcase"):
            reruns = case.findall("flakyFailure") + case.findall("rerunFailure") + case.findall("flakyError") + case.findall("rerunError")
            if reruns:
                flakes.append(f"{case.get('classname')}#{case.get('name')} reruns={len(reruns)}")
print("## Flaky test reruns")
print()
if not flakes:
    print("No reruns.")
else:
    print(f"{len(flakes)} test(s) needed a rerun:")
    for item in flakes:
        print(f"- {item}")
