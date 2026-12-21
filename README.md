# MineCord

**The all-in-one Minecraft server platform and Discord bot.** One configurable ecosystem for gameplay, player experience, server operations and community management. Pick an editable server profile, enable only the features you want, and connect your own Discord bot.

MineCord is open source. The current default architecture is a Paper plugin with an embedded JDA bot and local SQLite data. The Discord bot runs while the Minecraft Paper process is running; it is not a separate hosted always-on service.

> **Development status:** active development, no stable release yet. See [`docs/ROADMAP.md`](docs/ROADMAP.md) for what is done and planned, and [`CHANGELOG.md`](CHANGELOG.md) for recent changes.

## Product direction

MineCord is designed to adapt to Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and custom combinations.

- **Minecraft:** player/admin utilities, homes/warps/teleports, social/chat, economy, shops/auctions, ranks, claims/protection, moderation, progression, teams, game modes and server operations.
- **Discord:** moderation, automod, onboarding, verification, tickets, logs, role tools, giveaways, polls, suggestions, events, voice utilities, status and permitted Minecraft controls.
- **Shared systems:** linked identity, profiles, ranks/permissions, economy, teams, moderation cases, events, automation, notifications and audit history.
- **Toggle-first:** every user-facing module and meaningful subfeature is independently configurable. Presets are editable starting points, never forced lock-ins.

## Roadmap

Development is grouped into a Beta band and nine Major bands. See [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Current source layout

| Path | Purpose |
|---|---|
| [`plugin/`](plugin/) | Active Paper plugin with embedded JDA bot and SQLite storage |
| [`docs/`](docs/) | Product vision, 12-job roadmap, architecture and owner workflow |
| [`backend/`](backend/) and [`supabase/`](supabase/) | Parked hosted-platform experiment; not required for the default runtime |

## Build and installation

The current source targets the Paper/Java/JDA versions declared in `plugin/pom.xml` and plugin metadata. Use a matching Paper server. Build from source with Maven:

```bash
cd plugin && mvn -B -q verify
```

This runs the tests and produces `plugin/target/minecord.jar`.

For installation, Discord bot setup, permissions and data backups, see [`INSTALL.md`](INSTALL.md).

## Security and contributions

Never commit bot tokens, credentials, `.env` files, private databases or player data. See [`SECURITY.md`](SECURITY.md) and [`CONTRIBUTING.md`](CONTRIBUTING.md). MIT licensed; see [`LICENSE`](LICENSE).
