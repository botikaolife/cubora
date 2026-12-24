# ADR 0002: One configurable all-in-one platform

**Status:** accepted

## Context

MineCord aims to reduce the number of separate Minecraft plugins and Discord bots a server owner must configure, while remaining open source and simple to deploy.

## Decision

1. Build commonly needed Minecraft and Discord capabilities as MineCord modules.
2. Every user-facing module and meaningful subfeature is independently toggleable.
3. Modules use shared identity, permission, economy, notification, event and audit services where appropriate.
4. Provide optional compatibility adapters for specialist plugins. Core features do not require Vault, LuckPerms, PlaceholderAPI, Geyser, WorldEdit or another plugin.
5. Keep the embedded JDA bot as the default Discord runtime.
6. Profiles are editable settings bundles, not separate code forks.
7. Disabled modules register no outward behavior and do not delete stored data.

## Consequences

Specialist products such as advanced anticheat and full WorldEdit remain integration points unless explicitly promoted by the owner.
