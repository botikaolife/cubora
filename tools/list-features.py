#!/usr/bin/env python3
"""Writes docs/FEATURE_CATALOG.md from the launcher's feature list. Run it after a feature is added or reworded."""
import json
from pathlib import Path

root = Path(__file__).resolve().parent.parent
categories = json.loads((root / "launcher/src/main/core/feature-categories.json").read_text(encoding="utf-8"))
names = {f["id"]: f["name"] for c in categories for f in c["features"]}

out = ["# Features", "",
       "Everything Cubora can do. Each feature is a module with its own switch: on the launcher's Features page, "
       "with `/settings` in the game, or on Discord. Switching one off keeps its data.", "",
       "Besides these there are [several worlds on one server](WORLDS.md) (module `worlds`) and ready-made server types (`/profiles`).", "",
       "This page is made by `tools/list-features.py`; don't edit it by hand."]
for c in categories:
    out += ["", f"## {c['name']}", "", c["text"], "", "| Feature | What it does | Module |", "|---|---|---|"]
    for f in c["features"]:
        needs = "".join(f" Needs {names[n]}." for n in f.get("needs", []) if n in names)
        out.append(f"| {f['name']} | {f['text']}{needs} | `{f['id']}` |")
(root / "docs/FEATURE_CATALOG.md").write_text("\n".join(out) + "\n", encoding="utf-8")
