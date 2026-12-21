# Live test checklist (rows V1 and V2)

Use a throwaway Discord server and a test Paper 1.20.4 server. Stop at the first failure and report it with the console output.

**Build:** `mvn -B verify` passes; jar boots; no red console errors; `plugins/Minecord/minecord.db` created.

**Discord basics:** slash commands show (about 70; restart the Discord client if not). `/link` in game, DM the 6-digit code, linked. `/unlink` works. Joining unlinked shows `[Link Discord]` and `[Skip]`; both work.

**Bridge:** chat both ways; join, quit, death, advancement lines; `/bridge deaths off` then die: nothing posted; picture from Discord shows `[attachment]`; 10 rapid messages show a rate-limit reaction; green "Server started" embed on boot; red "Server stopped" embed with uptime on stop.

**`/setup` (Discord):** preview, Build, summary appears; pressing Build twice says a build is running; read-only channels stay read-only after `/unlock`.

**Gameplay:** homes, warps, spawn survive a restart; `/tpa`, `/back`, `/rtp` (cooldowns, safe landing); `/pay`, `/baltop`, offline pay; **two-player trade: shift-click and drag spam, then `kill -9` mid-trade: no item duplicated or lost**; kits and cooldowns; ranks from `ranks.yml`; `/profile`, `/seen`.

**Moderation:** `!ban <id>` on a higher role is refused; `/mute`, `/warn`, `/freeze`; AutoMod catches a banned word, an invite added by editing, and a repeated message; `/lockdown` then `/unlock` leaves read-only channels alone.

**Persistence:** restart the server; links, homes, balances, settings all still there.
