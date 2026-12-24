# Discord UX and bot design

Cubora's Discord bot is a first-class product. It should be useful even to a community member who never uses Minecraft, while cross-platform features remain available to linked players.

## Command design

- Prefer slash commands with clear command groups, descriptions and option names.
- Keep commands focused; use subcommands for related operations rather than dozens of near-duplicates.
- Validate input and permissions before making changes.
- Use autocomplete for guilds, categories, players, ranks and other known entities when it improves speed.
- Prefix commands remain optional compatibility behavior, with their own toggle and required gateway intents.
- Respect Discord's command/option description and interaction limits; do not silently truncate text.

## Components and responses

- Use buttons, select menus and modals when they remove unnecessary command steps.
- Every component must have a real action, expiry behavior and permission check.
- Re-check permissions, target hierarchy and current state when the interaction is submitted.
- Use ephemeral responses for private information, errors, confirmations and staff-only details.
- Use public messages for announcements and community content only when configured.
- Defer long-running interactions and edit the original response with completion/failure.
- Keep embeds compact, readable and consistent. Avoid walls of fields and emoji decoration without meaning.

## Permission and safety model

- Check both Discord permissions and Cubora's configured staff/role policy where relevant.
- Enforce bot role hierarchy and target hierarchy for role/member actions.
- Never allow a button or modal to bypass the permission check used by the slash command.
- Rate-limit expensive actions and public posting.
- Use confirmations for mass actions, server builder apply, restore, purge, mass role changes and destructive moderation.
- Audit sensitive actions with actor, target, guild, action and outcome; never log tokens or link codes.

## Guild isolation and setup

- Store all guild-specific settings under the correct guild ID.
- Server builder operations must be idempotent: a rerun should update known Cubora-managed resources, not duplicate everything.
- Preview changes before applying role/channel/category templates. When the bot joins, it asks first (`setup.first-run-dm`).
- Delete a channel or role only after an admin saw it in a list and agreed. A failed build deletes nothing.
- Everyone may see the `/setup` screen, but every press checks that the member is the owner or an Administrator.
- General chat and Minecraft chat are one channel. Joins and deaths are small grey lines in it.
- Do not edit or delete resources that Cubora does not own without explicit confirmation.
- Permission presets must be least-privilege and visible in the preview.
- Every Discord feature has its own module switch, with child switches for event types, channels, commands and scheduled messages where appropriate.

## Cross-platform behavior

- Resolve linked accounts through the linking service.
- Confirm the actor is allowed to perform the target Minecraft action.
- Handle a Minecraft server that is stopping, offline or unable to find the target.
- Send only the minimum useful player information to Discord; respect private profile and notification preferences.
- Use the shared audit/notification services rather than duplicating behavior in each command.

## Operations and API limits

- Respect Discord rate limits and interaction deadlines.
- Use configurable, sensible refresh intervals for status boards; do not poll at high frequency for decoration.
- Do not make a network call for every message if a cached or event-driven path is sufficient.
- Make scheduled messages pauseable and timezone-aware.
- Keep transcripts and logs under explicit retention settings.
