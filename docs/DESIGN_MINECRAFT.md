# Minecraft UX and interface design

MineCord should feel like one polished plugin, not a pile of unrelated command handlers. Every new feature must be discoverable, consistent, permission-safe and usable without reading Java source.

## Entry points

- **Commands** are the fast path. Use consistent names, aliases, clear arguments, tab completion and concise success/error messages.
- **Menus** are the discovery and management path. Use them for multi-step choices, browsing, pagination, settings and confirmations.
- **Configuration** is the advanced path. Every key has a default, validation and a short description in the sample config or guide.

A feature may be command-only when a menu adds little value, but important setup and browsing flows should have a GUI.

## Visual system

- Reuse the current shared message and GUI helpers before making new UI abstractions.
- Use a consistent title, accent, status and navigation language across menus.
- Keep labels short and readable; show the action and its cost/impact before confirmation.
- Use clear success, information, warning and error message styles.
- Do not fill menus with decorative panes just to occupy slots. Empty space is acceptable when it makes choices clearer.
- Use consistent pagination, Back and Close behavior.
- Do not add a cosmetic migration of every old menu as a standalone roadmap task. Improve a surface when a feature packet touches it or when the owner reports a concrete usability problem.

## Interaction safety

- Re-check permission and ownership on every click, not only when the menu opens.
- Confirm destructive or expensive actions: delete, reset, rollback, rank removal, large transfers, claim abandonment and profile apply.
- Show a preview for operations with broad effects.
- Never trust slot indices, display names or client-provided lore as authorization.
- Handle stale menus, offline players, full inventories, changed balances and database errors gracefully.
- Use transactions/escrow for item and money movement; explain failure without duplicating or destroying assets.

## Player clarity

- Every command has usage help and permission feedback.
- Show cooldowns and restrictions before the player wastes an attempt.
- Support offline targets only where the feature's data model permits it.
- Prefer UUID identity for stored player data; names are display values.
- Provide privacy controls for messages, notifications, profile visibility, social spy and cross-platform linking.
- Consider Bedrock/Geyser users: do not make an important action available only through hover text or a Java-only interaction.

## Settings and modules

- Every user-facing module has a master toggle.
- Meaningful child behaviors have child toggles: event types, chat channels, notification destinations, filters, GUI surfaces and automation triggers.
- Settings screens show enabled/disabled state and explain dependencies.
- Disabling a feature retains its stored data.
- Preset application previews what will change and never permanently locks the server into one mode.

## Performance

- Do not refresh menus or scoreboards every tick without a specific reason.
- Prefer event-driven updates and configurable refresh cadence.
- Avoid scanning every player/world/entity repeatedly for simple status displays.
- Cache only where invalidation is clear; correctness is more important than stale fast output.
