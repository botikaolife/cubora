# Configuration and data migration rules

## Current storage

The active plugin uses SQLite in `plugins/Minecord/` and forward-only migrations under the plugin's `db/` package. Existing installations may contain player links, economy balances, settings, moderation history and other module state. Preserve it.

## Database rules

1. Never edit a migration that may have shipped. Append a new migration.
2. Make schema changes additive where possible and keep old columns/data readable during transition.
3. Use transactions for multi-row state changes and inventory/economy escrow.
4. Do not drop a module's tables or rows when the module is disabled.
5. If a feature is removed or replaced, provide an explicit, reversible or clearly documented migration path.
6. Make migrations safe to retry or fail cleanly without leaving half-applied state.
7. Do not run migrations against the owner's live server as part of a Claude implementation task.

## Configuration rules

- Preserve existing config keys where possible.
- When a key is renamed, support the old key for a transition period or write a clear migration note.
- Validate types, ranges, IDs, durations, message templates and list entries.
- Provide safe defaults and comments in the shipped `config.yml`.
- Module disable must not delete data or silently reset unrelated config.
- Profile application changes settings, not player records. Show a preview and require confirmation for destructive resets.

## Historical notes

Earlier builds used flat YAML files such as `modlogs.yml`, `levels.yml` and `links.yml` in a `DiscordBot` data folder. The current Minecord project uses a different data layout. Consult the current database and migration implementation before promising automatic import; do not claim historical files are imported unless an import path exists and has been verified.
