# Vision

**Minecord is the one plugin a Minecraft server installs.** Drop in one jar, answer a few questions, and you get what normally takes 15 plugins and a weekend: economy, shops, auction house, ranks and VIP, teams, claims, minigames, chat, moderation, and a Discord server that builds itself and looks good.

## Product promises

1. **One jar, zero required dependencies.** No Vault, LuckPerms, EssentialsX, PlaceholderAPI or Discord bot hosting needed. (Optional compatibility bridges exist for other plugins, off by default. See ADR 0002.)
2. **Everything is a module you can switch off.** One toggle per feature in `/settings` and `/setup`. A disabled module registers no commands or listeners and never deletes data.
3. **Looks like it was made in 2027, not 2013.** One design system for Minecraft menus and chat, one for Discord embeds and server layouts. See `DESIGN_MINECRAFT.md` and `DESIGN_DISCORD.md`. No gray glass pane walls, no plain-text dumps.
4. **A Discord server in one click.** Teams, staff ladder, VIP ladder, channels, permissions, posted welcome and rules, ticket panel, verification, all from a theme. Hundreds of thousands of small servers must be able to use it, so all Discord state is per guild and builds are idempotent and resumable.
5. **Minecraft and Discord are one product.** One link, one settings model, one economy, one rank system. Discord roles and Minecraft ranks stay in sync.
6. **Honest quality.** Status labels only (`Planned`, `In progress`, `Implemented (untested)`, `Compiles`, `Unit tested`, `Integration tested`, `Verified live`). Never upgrade without evidence.

## Who it is for

- **Server owners** who want to install one thing and be done.
- **Small Discord communities** that want a good-looking server without hiring a designer.
- **Players** who want menus that are fast, clear and work on Java and Bedrock (Geyser).

## Non-goals (for now)

A web dashboard, a full anticheat, proxy/network (BungeeCord/Velocity) support, a paid tier. Parked: `backend/` and `supabase/` (the hosted-bot idea is tracked as row H10).

## Quality bar for every feature

Complete (logic, persistence, config, permissions, errors, tests, docs), toggleable, styled with the design system, usable by command **and** GUI, and Bedrock-friendly.
