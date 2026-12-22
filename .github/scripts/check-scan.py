#!/usr/bin/env python3
"""Fails the Security Scan when a scanner did not read the code or found something.

    check-scan.py semgrep <semgrep.json>
    check-scan.py trivy <trivy.json>

A scanner that can't read its input reports 0 findings, which looks like a clean scan. So this
compares what was read with what is in the repo: every Java and Kotlin file of the app for
Semgrep, every library in app/build.gradle for Trivy. Then it lists the findings.
On GitHub it also sets the output read=true, so that security.yml never uploads the empty result
of a scan that read nothing: GitHub would close all open alerts.
Exit code: 0 clean, 1 findings, 2 the code was not read.
"""

import json
import os
import re
import sys
from pathlib import Path


def fail(text, items=()):
    print(f"::error::{text}")
    for item in list(items)[:20]:
        print(f"  {item}")
    sys.exit(2)


def semgrep(report):
    sources = {p.as_posix() for kind in ("java", "kt") for p in Path("app/src/main").rglob(f"*.{kind}")}
    scanned = {Path(p).as_posix() for p in report["paths"]["scanned"]}
    if not sources:
        fail("No source file found in app/src/main")
    if sources - scanned:
        fail(f"Semgrep did not read {len(sources - scanned)} of {len(sources)} files", sorted(sources - scanned))
    if report["errors"]:
        fail("Semgrep could not read everything",
             (f"{e.get('path', '')} {e.get('type', '')}: {e.get('message', '')[:200]}" for e in report["errors"]))
    print(f"Semgrep read all {len(sources)} source files")
    return [
        f"{r['path']}:{r['start']['line']}: {r['check_id']}: {r['extra']['message'].strip().splitlines()[0]}"
        for r in report["results"]
    ]


def trivy(report):
    wanted = set(re.findall(r"^\s*implementation\s+['\"]([^:'\"]+:[^:'\"]+):", Path("app/build.gradle").read_text(), re.M))
    results = report.get("Results") or []
    read = {p["Name"] for r in results if r.get("Type") == "gradle" for p in r.get("Packages") or []}
    if not wanted:
        fail("No library found in app/build.gradle")
    if wanted - read:
        fail(f"Trivy did not check {len(wanted - read)} of the app's {len(wanted)} own libraries", sorted(wanted - read))
    print(f"Trivy checked {len(read)} libraries")
    findings = []
    for r in results:
        for v in r.get("Vulnerabilities") or []:
            fix = v.get("FixedVersion") or "no fix yet"
            findings.append(f"{v['PkgName']} {v['InstalledVersion']}: {v['VulnerabilityID']} {v['Severity']}, fixed in: {fix}")
        for s in r.get("Secrets") or []:
            # Never the secret itself: the log is public.
            findings.append(f"{r['Target']}:{s['StartLine']}: secret: {s['Title']}")
    return findings


def main():
    scanners = {"semgrep": semgrep, "trivy": trivy}
    if len(sys.argv) != 3 or sys.argv[1] not in scanners:
        sys.exit(__doc__)
    findings = scanners[sys.argv[1]](json.loads(Path(sys.argv[2]).read_text(encoding="utf-8")))
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            output.write("read=true\n")
    print("\n".join(sorted(findings)))
    print(f"{len(findings)} findings to fix")
    sys.exit(1 if findings else 0)


if __name__ == "__main__":
    main()
