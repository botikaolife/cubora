#!/usr/bin/env python3
"""Writes docs/PERMISSIONS.md from plugin.yml. Run from the root of the repository after changing a permission. Needs PyYAML."""
import pathlib
import re
import sys

import yaml

ROOT = pathlib.Path(__file__).resolve().parent.parent
RESOURCES = ROOT / "plugin/src/main/resources"
SOURCES = ROOT / "plugin/src/main/java"
# Whoever has one of these can change money, data or access for the whole server.
POWERFUL = {
    "minecord.*": "everything below",
    "minecord.admin": "reload, checks and reports",
    "minecord.settings": "switch every feature on or off and change its settings",
    "minecord.setup": "switch many features at once",
    "minecord.eco": "create and remove money",
    "minecord.automation.commands": "make the console run commands",
    "minecord.backups.restore": "replace all of Minecord's data",
    "minecord.datamove": "overwrite balances, homes and warps, and export everyone's",
    "minecord.privacy.admin": "read and delete a player's data",
}


def main():
    data = yaml.safe_load((RESOURCES / "plugin.yml").read_text(encoding="utf-8"))
    nodes, commands = data["permissions"], {}
    for name, c in data["commands"].items():
        commands.setdefault(c.get("permission"), []).append("/" + name)
    problems = [f"{p} is used by a command but not declared" for p in commands if p and p not in nodes]
    used = set()
    for f in SOURCES.rglob("*.java"):
        used |= set(re.findall(r'(?<!startsWith\()"(minecord\.[a-z][a-z.*-]*[a-z*])"', f.read_text(encoding="utf-8")))
    problems += [f"{p} is in the code but not declared" for p in sorted(used - set(nodes)) if not p.endswith((".yml", ".db"))]
    problems += [f"{p} is powerful but not for operators only" for p in POWERFUL if str(nodes[p].get("default")) != "op"]
    everyone = set(nodes["minecord.*"]["children"])
    problems += [f"{p} is missing under minecord.*" for p in nodes if p not in everyone and p != "minecord.*"]
    out = ["# Permissions", "", "Made by `tools/list-permissions.py` from `plugin.yml`.", "",
           "Give these with any permission plugin, for example LuckPerms. \"Everyone\" means that players have it from the start;",
           "\"operators\" means that only operators have it until you give it to someone. A switched off feature refuses its commands",
           "to everyone, whatever they may do.", "",
           "## Give these to few people", "", "| Permission | Whoever has it can |", "|---|---|"]
    out += [f"| `{p}` | {what} |" for p, what in POWERFUL.items()]
    for title, default in (("Everyone", "True"), ("Operators", "op"), ("Nobody, until you give it", "False")):
        rows = [p for p in sorted(nodes) if str(nodes[p].get("default", "op")) == default]
        if not rows:
            continue
        out += ["", f"## {title}", "", "| Permission | What it is for | Commands |", "|---|---|---|"]
        out += [f"| `{p}` | {nodes[p].get('description', '').replace('|', '/')} | {' '.join(f'`{c}`' for c in commands.get(p, []))} |" for p in rows]
    (ROOT / "docs/PERMISSIONS.md").write_text("\n".join(out) + "\n", encoding="utf-8")
    print(len(nodes), "permissions")
    for p in problems:
        print("PROBLEM:", p)
    return 1 if problems else 0


sys.exit(main())
