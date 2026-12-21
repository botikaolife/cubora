> **Superseded by [ROADMAP.md](ROADMAP.md) and [STATUS.md](STATUS.md).** Kept for history; it is out of date (it lists economy as not planned).

# Roadmap

Items are not marked done until they have been built and verified.

1. **Foundation (this change, awaiting a first real build):** SQLite storage with migrations, validated and restructured config, `CommandContext` and slash commands for all 49 commands (52 as of phase 3), per-feature switches, repository narrowed to the plugin.
2. **Account linking and `/pvp`:** better link flow and a per-player PvP toggle stored in the database.
3. **Chat bridge polish:** non-deprecated chat events, cleaner message formats, bridge channel changeable at runtime through the `settings` table.
4. **`/setup`:** configure channels and roles from Discord instead of editing `config.yml`.
5. **Hardening:** persist AFK and reminders; broaden tests; verify on a live server.
6. **Releases:** tagged versions with the built jar and changelog.

Ideas not planned: economy, automod, welcome messages, music.
