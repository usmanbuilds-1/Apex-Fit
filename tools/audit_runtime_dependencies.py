#!/usr/bin/env python3
"""Query known OSV advisories for Gradle-selected Maven modules. No user data."""
import json
import pathlib
import sys
import urllib.request
from datetime import datetime, timezone

def scan(rows, request):
    packages = {}
    for line in rows:
        variant, name, version = line.rstrip("\n").split("\t")
        if variant not in {"debugRuntimeClasspath", "releaseRuntimeClasspath"} or ":" not in name or not version:
            raise ValueError("Invalid dependency inventory")
        packages.setdefault((name, version), set()).add(variant)
    if not packages or set().union(*packages.values()) != {"debugRuntimeClasspath", "releaseRuntimeClasspath"}:
        raise ValueError("Missing runtime variant")
    findings = []
    keys = sorted(packages)
    for start in range(0, len(keys), 100):
        pending = [(key, None) for key in keys[start:start+100]]
        seen = set()
        while pending:
            queries = []
            for (name, version), token in pending:
                q = {"package": {"ecosystem": "Maven", "name": name}, "version": version}
                if token:
                    q["page_token"] = token
                queries.append(q)
            results = request(queries)
            if not isinstance(results, list) or len(results) != len(pending):
                raise ValueError("Incomplete OSV response")
            next_pending = []
            for (key, _), result in zip(pending, results):
                if not isinstance(result, dict):
                    raise ValueError("Invalid OSV result")
                for vuln in result.get("vulns", []):
                    findings.append({"name": key[0], "version": key[1], "variants": sorted(packages[key]), "id": vuln["id"]})
                token = result.get("next_page_token")
                if token:
                    if (key, token) in seen:
                        raise ValueError("Repeated OSV page token")
                    seen.add((key, token))
                    next_pending.append((key, token))
            pending = next_pending
    return {"modules": len(packages), "findings": findings}

def query(queries):
    req = urllib.request.Request("https://api.osv.dev/v1/querybatch",
        data=json.dumps({"queries": queries}).encode(), headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as response:
        return json.load(response)["results"]

def main():
    inventory, output = map(pathlib.Path, sys.argv[1:])
    report = {"status": "incomplete", "checked_at": datetime.now(timezone.utc).isoformat()}
    try:
        report.update(scan(inventory.read_text().splitlines(), query))
        report["status"] = "findings" if report["findings"] else "no_known_findings"
    finally:
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, indent=2) + "\n")
    print(f"OSV runtime audit: {report['status']}; {report['modules']} modules; {len(report['findings'])} findings")
    return 1 if report["findings"] else 0

if __name__ == "__main__":
    sys.exit(main())
