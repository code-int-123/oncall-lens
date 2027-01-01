#!/usr/bin/env python3
"""Merge JaCoCo exec files with the JaCoCo CLI."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

inputs = [Path(p) for p in sys.argv[1:-1] if Path(p).is_file()]
dest = Path(sys.argv[-1])
if not inputs:
    print("No JaCoCo exec files to merge.")
    raise SystemExit(0)
dest.parent.mkdir(parents=True, exist_ok=True)
cli = Path.home() / ".m2/repository/org/jacoco/org.jacoco.cli/0.8.12/org.jacoco.cli-0.8.12-nodeps.jar"
if not cli.is_file():
    subprocess.check_call([
        "mvn", "-B", "-q",
        "org.apache.maven.plugins:maven-dependency-plugin:3.6.1:get",
        "-Dartifact=org.jacoco:org.jacoco.cli:0.8.12:jar:nodeps",
    ])
if not cli.is_file():
    raise SystemExit("JaCoCo CLI jar is missing: " + str(cli))
subprocess.check_call(["java", "-jar", str(cli), "merge", *[str(p) for p in inputs], "--destfile", str(dest)])
print(dest)
