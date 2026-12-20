#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
# Forks must keep the torusapps.com credit. See NOTICE.
"""Rebuild SpyFind's stalkerware list from Echap's stalkerware-indicators.

1. Download ioc.yaml from https://github.com/AssoEchap/stalkerware-indicators
   (raw link: https://raw.githubusercontent.com/AssoEchap/stalkerware-indicators/master/ioc.yaml)
2. python3 make_list.py ioc.yaml
3. Writes stalkerware.json next to this script. Copy it to:
     - app/src/main/assets/stalkerware.json  (built into the app)
     - the website's main branch root         (the in-app "Update list" download)
Needs PyYAML:  pip install pyyaml
"""
import datetime, json, os, sys
import yaml

src = sys.argv[1] if len(sys.argv) > 1 else "ioc.yaml"
data = yaml.safe_load(open(src, encoding="utf-8"))
apps = []
for e in data:
    pk = sorted(set(e.get("packages") or []))
    certs = sorted({c.strip().upper().replace(":", "") for c in (e.get("certificates") or []) if c})
    apps.append({"n": e["name"], "p": pk, "c": certs})
out = {
    "version": datetime.date.today().isoformat(),
    "source": "Echap stalkerware-indicators (CC BY 4.0)",
    "apps": apps,
}
dst = os.path.join(os.path.dirname(os.path.abspath(__file__)), "stalkerware.json")
json.dump(out, open(dst, "w", encoding="utf-8"), separators=(",", ":"), ensure_ascii=False)
print(f"{len(apps)} families -> {dst}")
