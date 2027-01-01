#!/usr/bin/env python3
"""Rewrite Surefire XML so each file holds only the test cases for that class.

JUnit parallel class execution can land a finished case in another class file.
The testcase classname stays correct, so this regroups by that attribute.
"""
from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path


def regroup(folder: Path) -> None:
    if not folder.exists():
        return
    cases: dict[str, list[ET.Element]] = defaultdict(list)
    for path in sorted(folder.glob("TEST-*.xml")):
        root = ET.parse(path).getroot()
        for case in list(root.findall("testcase")):
            classname = case.get("classname") or root.get("name") or path.stem.removeprefix("TEST-")
            cases[classname].append(case)
        path.unlink()
    for classname, items in sorted(cases.items()):
        failures = sum(1 for case in items if case.find("failure") is not None)
        errors = sum(1 for case in items if case.find("error") is not None)
        skipped = sum(1 for case in items if case.find("skipped") is not None)
        time = sum(float(case.get("time") or 0) for case in items)
        suite = ET.Element(
            "testsuite",
            {
                "name": classname,
                "tests": str(len(items)),
                "failures": str(failures),
                "errors": str(errors),
                "skipped": str(skipped),
                "time": f"{time:.3f}",
            },
        )
        for case in items:
            suite.append(case)
        dest = folder / f"TEST-{classname}.xml"
        ET.ElementTree(suite).write(dest, encoding="utf-8", xml_declaration=True)


def main() -> None:
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else "e2e/target/surefire-reports")
    regroup(folder)


if __name__ == "__main__":
    main()
