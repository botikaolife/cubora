# ADR 0005: Toggle-first modules and editable server profiles

**Status:** accepted

## Context

MineCord must adapt to many server types without maintaining separate plugin versions or forcing owners to install features they do not want.

## Decision

- Every user-facing module has an independent master switch.
- Meaningful subfeatures, event types, channels, commands, notifications, automations and integrations have child switches when operators may reasonably want independent control.
- Disabling a module stops its commands, listeners, tasks, Discord handlers and outward behavior; it never deletes the module's stored data.
- Presets are editable bundles of settings, permissions, world rules and Discord setup defaults.
- Planned presets include Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and Custom.
- Applying a preset previews its effects, validates dependencies and preserves player data. Owners may edit any resulting setting.

## Consequences

Module dependencies must be declared and validated. Core shared services may remain active when enabled modules need them, but disabled features must not produce visible behavior. Presets must not create hard-coded server-type branches in feature logic.
