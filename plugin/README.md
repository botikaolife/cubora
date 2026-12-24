# Cubora plugin

The active Paper plugin with the embedded Discord bot. It supports Paper 1.20.1 and newer from one Java 17 jar, uses JDA 6 for Discord and SQLite for local persistence.

- Installation: [`../INSTALL.md`](../INSTALL.md)
- Features: [`../docs/FEATURE_CATALOG.md`](../docs/FEATURE_CATALOG.md)
- Contributing: [`../CONTRIBUTING.md`](../CONTRIBUTING.md)

Which commands exist depends on the modules that are switched on; `/settings` and `/help` in the game show them.

## Build

```bash
mvn -B -q verify
```

Run from this directory. It runs the unit tests and produces `target/minecord.jar`.
