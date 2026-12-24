# ADR 0001: Keep the Discord bot embedded in the Paper plugin by default

**Status:** accepted

## Context

The repository already contains a Java/JDA Discord bot integrated with the Paper plugin. The product promise is a simple open-source deployment with as few required services as possible.

## Decision

Keep Java + JDA and the embedded bot as the default deployment. One Cubora plugin jar hosts the Minecraft integration and Discord bot, using the server owner's bot token. The default installation does not require a separate bot host, web service, dashboard or shared Cubora account.

## Consequences

- The Discord bot runs only while the Paper process is running. It is not always-on when the Minecraft server is offline.
- Discord and Minecraft features share local services and data where appropriate.
- Thread boundaries must be respected: JDA callbacks cannot directly access Bukkit APIs.
- A standalone bot or shared hosted bot is a possible future deployment adapter, not an assumed current capability or required dependency.
- An earlier experiment with a hosted service (`backend/` and `supabase/`) was removed on 2026-12-24. It is still in the git history.
