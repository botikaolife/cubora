# Cubora: notes for Claude Code

Cubora is a plugin for Paper 1.20.1 and newer (built against the 1.20.1 API; version differences live in `compat/ServerCompat`) with an embedded JDA Discord bot and SQLite storage. The source is in `plugin/`. The code layout is in `docs/CODE_MAP.md`.

- **Build and test:** `cd plugin && mvn -B -q verify`. Run it once when a change is done, not after every edit.
- **Modules:** every user-facing feature is a module with its own switch, and meaningful subfeatures get switches too. A disabled module registers no commands, listeners, tasks or Discord handlers. Disabling never deletes data. Declare dependencies in `ModuleCatalog`.
- **Database:** migrations are append-only (`db/Migrations`). Never edit a step that may have shipped. Use transactions for money and items.
- **Threads:** Bukkit API calls stay on the main thread, and blocking database work stays off it (`Tasks.db`).
- **Permissions:** check them when the action runs, including GUI clicks and Discord interactions. Audit sensitive staff actions.
- **Git:** work on a `claude/<topic>` branch and open a draft PR. Never push to `main`, merge, force-push or delete branches.
- **Releases:** never create tags, releases or packages without the owner's explicit OK for that version.
- **Public repo:** never commit tokens, `.env` files, databases or player data.
- **Status:** say honestly what was built, what was tested and what was not live-tested.
- **Changelog:** add a `CHANGELOG.md` entry under "Unreleased" for user-visible changes.
- **No planning files:** roadmaps, to-do lists, video ideas, marketing drafts and work notes don't go into this repo. Tasks for contributors go in `docs/FIRST_TASKS.md`.
