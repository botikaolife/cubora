# Code map — use this instead of exploring the repository

Active product: `plugin/`. Package root: `plugin/src/main/java/com/mcserver/discordbot/`. Tests mirror the main package under `plugin/src/test/java/`.

## Main locations

| Path | Responsibility |
|---|---|
| `DiscordBotPlugin.java` | Paper plugin entry, config/database startup, bot lifecycle and gameplay startup |
| `game/GameplayModule.java` | Minecraft module construction and lifecycle wiring |
| `game/GameConfig.java` | Typed access to Minecraft gameplay configuration |
| `settings/` | Module catalog/registry, module lifecycle, persisted settings, setup presets and settings UI |
| `game/<feature>/` | Minecraft domain rules, stores, services, commands, listeners and runtime classes |
| `game/gui/` | Shared Minecraft menu helpers and navigation |
| `game/util/` | Shared player/message/inventory/money/task helpers |
| `commands/` | Discord commands, shared command context and slash-command specs |
| `modcmd/`, `admin/`, `community/`, `support/`, `automod/`, `bridge/`, `linking/`, `setup/`, `pvp/` | Discord and cross-platform feature areas |
| `guild/` | Discord community modules. `CommunityWiring` builds and binds them; `GuildModules` (per-server switches), `GuildConfig` (typed per-server settings), `Interactions` (button/select/modal router, ids `mc:<key>:...`), `DiscordTasks` (timer thread), `Staff`, `RoleSafety`, `DiscordAudit`. One sub-package per module: `verify`, `roles`, `profile`, `cases`, `antiraid`, `logs`, `tickets`, `giveaway`, `suggest`, `starboard`, `events`, `apps`, `voice`, `status` |
| `cross/` | Cross-platform modules. `CrossWiring` builds and binds them; `CrossModules` (ids, switches), `CrossContext` (who is this, staff tier, both audit trails, worker threads), `Cursors` (how far a feed or sync has read), `Confirmations` (single-use buttons). `SyncRule`/`RankSync`/`RankGrants` for ranks, teams, roles and permissions, `ModSync`/`MirrorStore` for bans and mutes, `Notifier` for private messages, plus one command class per module |
| `settings/FeatureList.java`, `game/settings/`, `cross/GuildOptions.java`, `cross/DiscordSettings.java`, `cross/SettingsOnDiscord.java` | One set of settings in three places, see [SETTINGS.md](SETTINGS.md). `FeatureList` reads the launcher's `feature-categories.json`, which is packed into the jar. **A new setting for one Discord server belongs in `GuildOptions`**; a new module that gives rights or runs commands belongs in `SettingsOnDiscord.GUARDED` |
| `settings/Profile*`, `settings/BuiltInProfiles.java`, `game/profile/` | Server profiles: presets, YAML format, versions, plan/apply/undo, and the `/profiles` command and menu. `settings/ModeModules.java` declares the mode modules and their settings |
| `game/mode/` | Hearts, hardcore lives, world rules, and what the world-based modes share: `LandGuard` (protection events; plots, islands and factions extend it), `ModeWorlds` (generated worlds), `CreativeKeeper` (survival items kept aside), `BlockJobs` (large block changes over several ticks), `Grid` |
| `game/plot/`, `game/island/`, `game/mine/`, `game/faction/`, `game/roleplay/` | One package per game mode |
| `game/friend/`, `game/party/`, `game/clan/`, `game/group/` | Social modules, declared in `settings/SocialModules.java`. Each has a `Book` (memory, main thread) and, except parties, a `Store` (SQLite). `group/` holds what they share: `AskLimits` (invitations), `Privacy`, `GroupChat` and `GroupPvp`. The Discord side is `cross/ClanSync`, `ClanSyncStore` and `ClanCommand` |
| `game/troll/` | Harmless pranks, `/troll`. `HiddenItems` (always on) keeps what the vanish prank took out of sight. Declared in `settings/ExtraModules.java` |
| `game/sheep/` | Hide among the sheep, `/sheep`. `Flock` holds the roles and is pure. Declared in `settings/ExtraModules.java` |
| `game/sound/` | Hands players the pack of recorded sounds, see [SOUNDS.md](SOUNDS.md). `PackDoor` answers web requests on the Minecraft port. Declared in `settings/ExtraModules.java` |
| `game/login/` | Password login for servers with online mode off, declared in `settings/ExtraModules.java`. `LoginModule` decides at the door which account a name is and asks for the password; `Waiting` holds everything back until then. A module that reaches players without a command or a cancellable event asks `LoginModule.waiting`; what belongs to arriving can wait for `LoggedInEvent`. `ConsoleFilter` keeps typed passwords out of the log. `LoginRules`, `PasswordHash`, `Tries` and `Codes` are pure |
| `game/skin/`, `game/combat/` | Skins for servers with online mode off (`SkinSource` asks Mojang, never on the main thread) and fighting as in 1.8, on or off for each world. Declared in `settings/ExtraModules.java` |
| `game/arena/`, `game/gameevent/` | Declared in `settings/PlayModules.java`. `ArenasModule` (commands, queues) runs `Match`es; `PlayerKeeper` is always on and keeps items safe, using `mode/KeptState`; `Standing`, `QueueBook`, `Blueprint` and `Arena` are pure. `EventsModule` keeps the clock and commands, with one `Runner` per event type; `EventRules` is pure. `PlayRewards` pays both, once. The Discord side is `cross/GameEventCommand`, `GameEventText` and `EventPostStore` |
| `game/custom/` | Declared in `settings/CustomModules.java`, wired in `CustomWiring`. `Trigger`, `Condition`, `Step` and `Schedule` parse the lines owners write; `CustomFile` keeps YAML as the only source and checks every edit; `Editing` guards and audits changes; `ScriptRunner` does the steps, with the loop guard; `AutomationModule` decides when a rule runs. A command step always gets a tick of its own, because Minecraft 1.20.3+ delays commands started inside another one. Discord: `cross/AutomationOnDiscord`. |
| `game/ops/` | Declared in `settings/OpsModules.java`, wired in `OpsWiring`. `OpsAlerts` is where every module tells staff something, and stores it as a signal. `HealthModule` measures; `Watch`, `Trend`, `WaveDetector` and `StaffPowers` are pure. `BackupFiles` makes and checks backups; `RestoreStep` puts one back at the start, before config and database are read. `PersonalData` says for every table what a copy and a deletion do with it: **a new table must be added there, or its test fails**. `Erasures` carries out approved deletions at the start, before any module loads. Discord: `cross/OpsCommand` and `cross/MyDataCommand`. |
| `game/perm/`, `game/chestshop/` | Permission groups and chest shops, declared in `settings/ExtraModules.java`. `GroupBook` decides what a player may do and is pure; `GroupsModule` puts that on the player as one attachment, and stands aside while LuckPerms is there. `ShopBook` is the memory, `ShopStore` holds the items of a sale (`mc_shop_holds`) until both sides have theirs; what a crash left over is put right at every start, also with the module off |
| `game/hub/` | The lobby, declared in `settings/ExtraModules.java`. `HubPlan` is the ready-made village and is pure (`HubCanvas` holds the blocks, `HubBuildings` and `HubNature` draw into it); use only block names that are the same in every version. `JumpCourse` decides the next parkour block and is pure; `EndlessParkour` runs it and writes down each block that stands (`mc_hub_blocks`), so a crash leaves none. `HubPerks` is the compass, double jump and speed. After changing `HubPlan`, raise its `VERSION`: servers then build it again at the next start and keep the old one in `plugins/Cubora/old-lobby`. `HubFigures` keeps mobs and texts that are never saved with the world. Arenas from `/hub games` stand in the same world at z 500 |
| `OldName.java` | All that still knows the name from before 1.0.0-beta.3: moves the data folder, and keeps old permissions and marks on items working. The launcher has the same in `core/old-name.js`, the database in migration 23 |
| `game/worlds/`, `game/WorldGate.java` | Several game worlds with features, rules and items of their own, declared in `settings/ExtraModules.java`; see [WORLDS.md](WORLDS.md). `BuildFile` reads uploaded buildings and is pure; `Builds` places them. **A new module that is play in a world belongs in `WorldBook.FEATURES`** `FrontDoor` (always on) lets nobody in while worlds or the lobby are being made and prints the line the launcher waits for |
| `game/oneblock/` | One Block: `Phases` is the pure table of blocks, `OneBlockModule` puts the next one there |
| `game/panel/` | The panel at the side of the screen. `PanelLook` reads what the owner wrote and is pure; `PanelQuestion` asks the owner once whether they want it |
| `game/mainrules/`, `game/unlock/`, `game/mode/SideGuard.java` | Keep inventory, the open or closed Nether and End (the server's settings, and `WorldRule` for one world), and gear by day. `Unlocks` is pure. Votes on these are `cross/SettingVoteCommand` and `SettingVoteStore` |
| `game/twist/`, `game/hunt/` | Challenges (called twists in the code) and Manhunt, declared in `settings/ExtraModules.java`; see [TWISTS.md](TWISTS.md). One file per twist, listed in `Twists.ALL`. `TwistsModule` waits until somebody starts a round, then runs a new object per world and lets it hear only events of that world; which twist a world has is the rule `twist` in `WorldsModule`. `Hunt` holds the roles of a round and is pure; `ManhuntModule` does the rest |
| `game/friend/FriendMenus.java`, `PartyMenus`, `ClanMenus` | Click menus. Buttons run the ordinary commands as the player, so checks live in one place. `group/GroupMenus.java` holds what they share |
| `api/` | The public API: `CuboraApi`, `CuboraEconomy`, `LandGuard` and the events. The only package other plugins may use; within one `VERSION` only add to it |
| `game/api/`, `game/hook/` | Declared in `settings/ConnectModules.java`. `ApiModule` answers the API and sends its events. Each connection to another plugin is a `Hook`, which waits for that plugin and survives a version that does not fit. Modules never ask a hook: they ask `Outside`, which answers harmlessly when nothing is connected. `PlayerFacts` holds the placeholder values. PlaceholderAPI's two classes are in `plugin/src/compile-only` and stay out of the jar |
| `game/lang/` | Every text goes through `Msg` or the menus in English; `Phrases` recognises it and gives the translation, `DiscordWords` does it for what the bot sends. Languages are folders in `translations/`, each with `all.yml` or the three files. After changing texts run `npm run texts` for the launcher, then `tools/list-messages.py` (it writes `en/all.yml` too) |
| `game/move/`, `game/doctor/` | `/datamove`: `EssentialsFiles` and `OtherMoney` read, `MoveStore` writes in one transaction, `ExportWriter` exports. `/cubora check`: `Doctor` collects, `Checkup` judges and is pure |
| `db/` | SQLite database, migrations and row mapping |
| `resources/plugin.yml` | Bukkit/Paper commands and permissions |
| `resources/config.yml` | Default plugin configuration |
| `setup/` | The Discord server builder. `Blueprint` holds every channel and role and picks them from the answers (`SetupChoices`), `Look` is one theme file, `ServerMatch` finds what a server already has, `SetupPlanner` and `ServerBuilder` preview and build, `SetupCommand` and `SetupScreens` are the screens. `ServerAddress` and `ServerCounter` keep the locked channels at the top (address, version, who is playing), `ServerQuestions` answers "ip?". `Adoption` recognises a Discord server built for another Minecraft server and takes its channels over. `bridge/ConsoleChannel` posts the console, only ever through `ConsoleScrubber` |
| `cross/NameTags.java`, `cross/OpAdmin.java` | Discord rank on names in game, the call mark and `/incall`; the Administrator role for linked OPs. Both belong to `ranksync` |
| `community/WelcomePicture.java`, `PixelFont` | The drawn welcome picture. It brings its own letters, because server computers often have no fonts |
| `guild/logs/GameLog.java` | Minecraft's lines for the Discord log; the listener lives with the `logs` module |
| `resources/themes/` | Discord themes, one file each: see `DISCORD_THEMES.md` |
| `plugin/src/test/java/` | JUnit tests; add tests beside the relevant feature area |

### The launcher (`launcher/`)

An Electron app in plain JavaScript, without a build step. It only talks to the server through its console and files, so the plugin does not know about it.

| Path | Responsibility |
|---|---|
| `src/main/core/launcher.js` | The list of servers, which one is open, and adding another |
| `src/main/core/game-server.js` | Everything about one server, without a window: installing, start, worlds, settings, backups, updates |
| `src/main/core/store.js` | What the launcher remembers, with one record for each server |
| `src/main/core/server.js` | The Paper process: states, who is on, typing commands and collecting their answers |
| `src/main/core/features.js` | Reads the console's answer to `/settings list`. **Changing the format of `SettingsAdmin.describe` breaks the Features page**, so change both |
| `src/main/core/feature-categories.json` | The features in plain words, by category, for the setup and the Features page. `LauncherCategoriesTest` in the plugin checks it against `ModuleCatalog` |
| `src/main/core/worlds.js` | The kinds of worlds in the setup, and the console format of `/worlds json` (see `WORLDS.md`) |
| `src/main/core/discord-settings.js` | The settings of a Discord server, and the console format of `/settings discord` (see `SETTINGS.md`) |
| `src/renderer/pages/discord*.js`, `bot-steps.js` | The Discord bot page: making a bot, building the server, settings, writing as the bot |
| `src/main/core/importing.js`, `nbt.js` | Recognises and copies a server made elsewhere |
| `src/main/core/own-world.js` | A world the user brings: reads it, makes it the first world, or puts it in the place of a world Cubora has just made (while the server is off) |
| `src/main/core/friends.js`, `playit.js` | The address for friends. `playit.js` talks to playit.gg and its program (version and checksums are at the top); `friends.js` decides which server's address is open; servers share one address unless two are on at once. `tools/try-playit.js` checks both against the real thing, without an account |
| `src/main/core/remove.js` | Deleting a server's own folders, and every reason to refuse. Tests in `test/remove.test.js` |
| `src/main/core/leftover.js` | Ends a helper program that an earlier launcher left running |
| `src/renderer/pages/work.js` | What is being done, in the middle of the window, with the time left |
| `src/main/core/archive.js` | A whole server as one zip, without secrets, and unpacking what comes from elsewhere |
| `src/main/core/setups.js` | A setup as a code or file. Everything read from one is checked, because a stranger may have made it |
| `src/main/core/turns.js`, `places.js`, `drive.js`, `google.js` | One server that friends run in turns: who has the turn, and where the newest world is (a folder, or one file on Google Drive through its API) |
| `src/main/core/plugins.js`, `modrinth.js`, `zip.js` | The Plugins page: what a jar says about itself, adding and switching off, and finding plugins on Modrinth |
| `src/main/core/sounds.js`, `sound-list.json` | Recorded sounds: trimming, encoding, and the resource pack made of them. **A new sound is one line in `sound-list.json`** |
| `src/main/core/widget.js`, `core/desktop.js`, `src/main/widget-window.js`, `src/widget/` | The desktop widget. `desktop.js` keeps it on the Windows desktop above live wallpapers; `tools/try-widget.js` tries that on Windows |
| `src/main/core/phone.js`, `remote.js`, `deck.js`, `src/phone/` | Phone control. `phone.js` pairs phones, locks every message, and says who may do what: `ALLOWED` for every phone, `HELPER` for invited helpers, `HELPER_SEES` for what they are shown. `remote.js` is the way in from outside (cloudflared, ntfy.sh). `deck.js` checks the actions of your own and turns them into commands. `src/phone/` is the page: `link.js` is the way to the launcher at home, `app.js` the frame. It draws the launcher's own `renderer/pages/`, where `app.phone` hides what only works on the computer |
| `../phone-app/` | The page and the Android app used from anywhere. `web/find.js` finds and talks to a launcher, `web/app.js` keeps the keys and runs the launcher's page in the sandbox of `frame.html`. `android/` is a frame around it. See its README |
| `../website/` | The website at botikaolife.github.io/cubora. Its privacy page is made from `docs/PRIVACY.md` |
| `src/main/core/resource-pack.js`, `stats.js` | Checking a resource pack address; memory, processor and tick speed for the home page |
| `src/main/core/memory-table.js` | Suggested memory by number of players; the measurements are in `PERFORMANCE.md` |
| `src/main/core/themes.js`, `src/renderer/themes/` | The looks. A new theme is a CSS file, its line in `index.html` and a line in `themes.js` |
| `src/main/core/` others | One job each: `java`, `paper`, `backups`, `discord`, `releases`, `properties`, `net`; `sources` has every outside address |
| `src/main/main.js`, `preload.js` | The window, and the list of actions a page may call |
| `src/renderer/pages/` | One file for each page. A new page also needs a line in `index.html` and in `PAGES` in `app.js` |
| `src/renderer/app.js`, `ui.js` | Drawing the current page and the menu; shared parts. `h()` makes elements; text is never read as HTML |
| `test/` | `npm test`, needs no server |

## Where to start on a change

1. The relevant table row in this file.
2. One existing sibling module that uses the closest pattern.
3. Exact shared files needed for wiring.

## Minecraft module recipe

Prefer one cohesive feature package, for example `game/<feature>/`, containing only the layers it actually needs:

1. **Rules/model** — pure Java validation and state transitions where possible.
2. **Store/repository** — SQLite access; append a new forward-only migration only when new persistent structure is required.
3. **Service** — coordinates rules and persistence; does not block the Paper main thread.
4. **Command/GUI/listener** — thin Paper adapter; check permissions at the point of action.
5. **Runtime lifecycle** — register and unregister commands, listeners and tasks through the module manager.
6. **Settings catalog** — stable module ID, master toggle, meaningful child toggles, config definitions and dependencies.
7. **Discoverability** — command help, tab completion and settings/setup description.
8. **Focused tests** — pure rules and important store/state transitions.

Existing code has used `GameplayModule`, `ModuleCatalog`, `ModuleManager`, `GameConfig`, `HelpTopics` and `plugin.yml` for wiring. Inspect the exact current APIs before modifying them.

### Toggle contract

When the module is disabled:

- Do not register its commands, listeners, scheduled tasks or externally visible behavior.
- Cancel owned tasks and release listeners/handlers when the lifecycle supports runtime disable.
- Keep existing data intact.
- Keep shared dependencies alive only if another enabled module needs them.
- Show a clear reason if the feature cannot enable due to a missing dependency or configuration error.

### Data rules

- Never edit a migration that may have shipped; append a migration.
- Use transactions for balances, trade escrow, shop/auction transfers, inventory snapshots and other coupled state changes.
- Do not perform blocking SQLite or network operations on the Paper main thread.
- Make retries safe where an external action can be repeated.

## Discord module recipe

- Use the existing `BotCommand` / `CommandContext` pattern where applicable; keep slash and prefix behavior aligned only where both are intentionally supported.
- Define slash options in the current slash-spec mechanism if the command requires it.
- Gate all commands and event listeners through the owning module's settings.
- Enforce Discord permission and role hierarchy at execution time, not only when displaying a command.
- Use ephemeral responses for private failures, moderation details and account data; public messages are opt-in/configured.
- Defer slow interactions and handle timeouts/failures explicitly.
- Key guild-specific configuration and data by guild ID.

## Shared Minecraft + Discord features

Resolve linked identities through the existing linking service. Never accept an unverified player name or Discord ID as proof of identity. Cross-platform writes must check the actor's permission in the target system and create an audit record. Use Paper's scheduler before touching Bukkit objects from JDA callbacks.

## Build and tests

Run once when a change is done:

```bash
cd plugin && mvn -B -q verify
```

This runs all unit tests and builds `target/cubora.jar`.
