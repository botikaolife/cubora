# Contributing to Cubora

Thanks for helping. **New here?** Start with [your first contribution](docs/FIRST_CONTRIBUTION.md) and pick one of the [first tasks](docs/FIRST_TASKS.md). Many need no Java. Only have an idea? See [ideas](docs/IDEAS.md).

## Help translate, it takes one file

No code needed. Download [`translations/en/all.yml`](translations/en/all.yml), let Claude or another AI translate it, check it and upload it in the browser: [the easy guide](docs/TRANSLATING.md) has the prompt to copy.

## Code

This page has the rules for code. The plugin lives in `plugin/`. Source locations are in [`docs/CODE_MAP.md`](docs/CODE_MAP.md).

### Build and test

You need JDK 17 or newer, and Maven.

```bash
cd plugin && mvn -B -q verify
```

This runs the unit tests and produces `plugin/target/cubora.jar`. Before opening a PR, try your change on Paper 1.20.1 and on the latest stable Paper when you can. The build uses the 1.20.1 API: do not raise it, and put calls that differ between versions in `compat/ServerCompat`.

### Rules for code

- **Every user-facing feature is a module with its own switch.** Meaningful subfeatures get switches too. A disabled module registers no commands, listeners, tasks or Discord handlers. Disabling never deletes data. Declare module dependencies in `ModuleCatalog`.
- **Simple and fast stays the rule.** Something new is off, or out of sight, until the user asks for it, and costs nothing while it is off. The launcher's first screens get no extra steps.
- **Migrations are append-only** (`db/Migrations`). Never edit a migration that may have shipped. Use transactions for balances, escrow and items.
- **Threads:** Bukkit calls stay on the main thread, and blocking database work goes through `Tasks.db`. Respect JDA's threads.
- **Permissions:** check them when the action runs, including GUI callbacks and Discord interactions.
- **Shared services:** reuse the existing ones (economy, audit, settings) instead of duplicating them.
- **Tests:** add focused tests for rules and risky state changes.
- **Secrets:** never commit tokens, `.env` files, databases or player data.

## Pull requests

- Use one feature branch per change, and keep commits scoped to it.
- In the PR description, say:
  - what players or admins will see,
  - which modules, settings and permissions it touches,
  - what changes in the config or database,
  - how you tested it.
- Add a line to `CHANGELOG.md` under "Unreleased".

## Licence

Cubora is under the [AGPL, version 3 or later](LICENSE), with the terms in [NOTICE.md](NOTICE.md). By opening a pull request you offer your change under the same licence and terms. Only add code or files that may be used that way. An addon of your own, outside this repository, may have any licence.

## Scope

Don't make the plugin depend on a hosted service. Optional integrations must not be required for core features.
