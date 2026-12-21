# MineCord

**The all-in-one Minecraft server platform and Discord bot.** One configurable ecosystem for gameplay, player experience, server operations and community management. Pick an editable server profile, enable only the features you want, and connect your own Discord bot.

MineCord is open source. The current default architecture is a Paper plugin with an embedded JDA bot and local SQLite data. The Discord bot runs while the Minecraft Paper process is running; it is not a separate hosted always-on service.

> **Development status:** active development. The repository contains useful Minecraft and Discord foundations, but roadmap capabilities are not automatically implemented, built or live-verified. Check [`docs/STATUS.md`](docs/STATUS.md) and [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Product direction

MineCord is designed to adapt to Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and custom combinations.

- **Minecraft:** player/admin utilities, homes/warps/teleports, social/chat, economy, shops/auctions, ranks, claims/protection, moderation, progression, teams, game modes and server operations.
- **Discord:** moderation, automod, onboarding, verification, tickets, logs, role tools, giveaways, polls, suggestions, events, voice utilities, status and permitted Minecraft controls.
- **Shared systems:** linked identity, profiles, ranks/permissions, economy, teams, moderation cases, events, automation, notifications and audit history.
- **Toggle-first:** every user-facing module and meaningful subfeature is independently configurable. Presets are editable starting points, never forced lock-ins.

## The 12-job roadmap

Development is organized into 12 meaningful jobs grouped into Beta and Major release bands—not hundreds of micro-tasks. See [`docs/ROADMAP.md`](docs/ROADMAP.md). The 12 jobs reduce planning overhead; they are not a guarantee that every long-term capability fits into exactly 12 Claude usage windows.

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

**The repository owner runs Maven whenever they choose. Claude Code must never run Maven or local tests.** See [`docs/OWNER_GUIDE.md`](docs/OWNER_GUIDE.md) and [`docs/BUILD_LOG.md`](docs/BUILD_LOG.md).

For installation, Discord bot setup, permissions and data backups, see [`INSTALL.md`](INSTALL.md).

## GitHub development and releases

When GitHub MCP is connected, Claude may update a scoped feature branch and open a **draft pull request**. It must not push to the default branch or merge. GitHub Actions are manual-only by default. A version tag does not automatically publish a release; release publication requires an explicit owner approval and a manual confirmation-gated workflow.

## Security and contributions

Never commit bot tokens, credentials, `.env` files, private databases or player data. See [`SECURITY.md`](SECURITY.md) and [`CONTRIBUTING.md`](CONTRIBUTING.md). MIT licensed; see [`LICENSE`](LICENSE).
## Starting with Claude Code

After opening this repository in Claude Code, connect GitHub MCP if you want Claude to prepare branches and draft pull requests. Copy the ready-to-use startup instructions from [`CLAUDE_START_PROMPT.md`](CLAUDE_START_PROMPT.md). Claude must follow [`CLAUDE.md`](CLAUDE.md); Maven builds remain owner-controlled.
