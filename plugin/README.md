# MineCord plugin

The active Paper/Purpur plugin with the embedded Discord bot. It supports Paper 1.20.1 and newer from one Java 17 jar, uses JDA 5 for Discord and SQLite for local persistence.

- Installation: [`../INSTALL.md`](../INSTALL.md)
- Product direction: [`../docs/VISION.md`](../docs/VISION.md)
- Features and status: [`../docs/FEATURE_CATALOG.md`](../docs/FEATURE_CATALOG.md) and [`../docs/ROADMAP.md`](../docs/ROADMAP.md)
- Contributing: [`../CONTRIBUTING.md`](../CONTRIBUTING.md)

Use the in-game help/settings/setup surfaces to discover commands and enabled modules. The exact available command set depends on the modules enabled in the current build; do not rely on the future roadmap as a list of shipped commands.

## Build

```bash
mvn -B -q verify
```

Run from this directory. It runs the unit tests and produces `target/minecord.jar`.
