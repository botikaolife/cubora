# MineCord plugin

The active Paper/Purpur plugin with the embedded Discord bot. It currently targets Paper 1.20.4 and Java 17, uses JDA 5 for Discord and SQLite for local persistence.

- Installation: [`../INSTALL.md`](../INSTALL.md)
- Product direction: [`../docs/VISION.md`](../docs/VISION.md)
- Current implementation evidence: [`../docs/STATUS.md`](../docs/STATUS.md) and [`../docs/FEATURE_AUDIT.md`](../docs/FEATURE_AUDIT.md)
- Work order: [`../docs/NEXT.md`](../docs/NEXT.md) and [`../docs/ROADMAP.md`](../docs/ROADMAP.md)

Use the in-game help/settings/setup surfaces to discover commands and enabled modules. The exact available command set depends on the modules enabled in the current build; do not rely on the future roadmap as a list of shipped commands.

## Build

```bash
mvn -B -q verify
```

Run from this directory. The owner controls local builds during Claude Code development and tells Claude when a build result is available; Claude never runs Maven or tests. GitHub Actions are manual-only. See `../docs/GITHUB_WORKFLOW.md` for feature-branch, draft-PR and guarded-release rules.
