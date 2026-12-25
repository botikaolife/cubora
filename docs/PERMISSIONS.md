# Permissions

Made by `tools/list-permissions.py` from `plugin.yml`.

Give these with any permission plugin, for example LuckPerms. "Everyone" means that players have it from the start;
"operators" means that only operators have it until you give it to someone. A switched off feature refuses its commands
to everyone, whatever they may do.

## Give these to few people

| Permission | Whoever has it can |
|---|---|
| `cubora.*` | everything below |
| `cubora.admin` | reload, checks and reports |
| `cubora.settings` | switch every feature on or off and change its settings |
| `cubora.setup` | switch many features at once |
| `cubora.eco` | create and remove money |
| `cubora.automation.commands` | make the console run commands |
| `cubora.backups.restore` | replace all of Cubora's data |
| `cubora.datamove` | overwrite balances, homes and warps, and export everyone's |
| `cubora.privacy.admin` | read and delete a player's data |

## Everyone

| Permission | What it is for | Commands |
|---|---|---|
| `cubora.achievements` | See achievements | `/achievements` |
| `cubora.appeal` | Use /appeal | `/appeal` |
| `cubora.arenas` | Play in arenas and duel other players | `/arena` `/duel` |
| `cubora.auction` | Browse the auction house | `/ah` |
| `cubora.auction.buy` | Buy and bid on the auction house |  |
| `cubora.auction.sell` | List items on the auction house |  |
| `cubora.back` | Use /back | `/back` |
| `cubora.back.death` | /back also returns to the place you died |  |
| `cubora.backpack` | Use the double ender chest |  |
| `cubora.balance` | Check your balance and history, see /baltop | `/balance` `/baltop` `/transactions` |
| `cubora.balance.others` | Check other players' balances |  |
| `cubora.bank` | Use the bank | `/bank` |
| `cubora.banknote` | Write banknotes with /withdraw | `/withdraw` |
| `cubora.banknote.redeem` | Cash banknotes by right-clicking them |  |
| `cubora.bounty` | List and check bounties | `/bounty` |
| `cubora.bounty.claim` | Collect bounties by killing their target |  |
| `cubora.bounty.set` | Place and cancel bounties |  |
| `cubora.chat.channel` | Switch between global and local chat | `/channel` |
| `cubora.chestshops` | Buy from and sell to chest shops | `/chestshop` |
| `cubora.chestshops.create` | Make chest shops |  |
| `cubora.claims` | Claim land and manage your claims | `/claim` `/unclaim` `/trust` `/untrust` `/claims` `/claimflag` |
| `cubora.clans` | Join and run a team | `/team` |
| `cubora.crates` | See crates, odds and keys | `/crate` |
| `cubora.crates.open` | Open crates |  |
| `cubora.daily` | Claim the daily reward | `/daily` |
| `cubora.events` | See Discord events in Minecraft and answer them | `/events` |
| `cubora.factions` | Join and run a faction | `/faction` |
| `cubora.friends` | Have friends with /friend | `/friend` |
| `cubora.gameevents` | See and take part in server events | `/gameevent` |
| `cubora.groups` | See your own permission groups | `/group` |
| `cubora.hearts` | See hearts | `/hearts` |
| `cubora.hearts.revive` | Revive an eliminated player with your hearts |  |
| `cubora.hearts.withdraw` | Turn a heart into an item |  |
| `cubora.help` | Use /help | `/help` |
| `cubora.homes` | Use /sethome /home /homes /delhome /renamehome | `/sethome` `/home` `/homes` `/delhome` `/renamehome` |
| `cubora.hub` | Go to the hub and use its figures and parkour | `/hub` |
| `cubora.islands` | Have an island | `/island` `/skillissue` |
| `cubora.jobs` | Have jobs and earn from them | `/jobs` |
| `cubora.kit` | Use /kit and /kits | `/kit` `/kits` |
| `cubora.link` | Use /link to link your Discord account | `/link` |
| `cubora.lives` | See lives | `/lives` |
| `cubora.lives.give` | Give one of your lives to someone |  |
| `cubora.mail` | Read your mail | `/mail` |
| `cubora.mail.send` | Send mail |  |
| `cubora.manhunt` | Play Manhunt | `/manhunt` |
| `cubora.menus` | Open custom menus | `/menu` |
| `cubora.mines` | Use mines, /rankup and /prestige | `/mine` `/rankup` `/prestige` |
| `cubora.mydata` | See, copy or ask to delete your own data | `/mydata` |
| `cubora.panel` | Hide or show the on-screen panel | `/panel` |
| `cubora.parties` | Start and join parties | `/party` |
| `cubora.pay` | Use /pay | `/pay` |
| `cubora.plots` | Claim and use plots | `/plot` |
| `cubora.profile` | Use /profile /stats /playtime /seen | `/profile` `/stats` `/playtime` `/seen` |
| `cubora.profile.others` | Look at other players' profile and stats |  |
| `cubora.pvp` | Use /pvp to turn your own PvP on or off | `/pvp` |
| `cubora.quests` | Do daily quests | `/quests` |
| `cubora.ranks` | Use /ranks | `/ranks` |
| `cubora.report` | Use /report | `/report` |
| `cubora.roleplay` | Characters, /ooc, /emote and /roll | `/character` `/ooc` `/emote` `/roll` |
| `cubora.rtp` | Use /rtp | `/rtp` |
| `cubora.season` | See and claim the season track | `/season` |
| `cubora.sheep` | Play hide among the sheep | `/sheep` |
| `cubora.shop` | Open and buy from the server shop | `/shop` |
| `cubora.shop.sell` | Sell items to the server shop | `/sell` |
| `cubora.social.ignore` | Use /ignore | `/ignore` |
| `cubora.social.msg` | Send private messages and use /reply and /msgtoggle | `/msg` `/reply` `/msgtoggle` |
| `cubora.spawn` | Use /spawn | `/spawn` |
| `cubora.tpa` | Send and answer teleport requests | `/tpa` `/tpahere` `/tpaccept` `/tpdeny` `/tpcancel` |
| `cubora.trade` | Use /trade | `/trade` |
| `cubora.twist` | See which funny twist a world has | `/twist` |
| `cubora.unlink` | Use /unlink to remove your Discord link | `/unlink` |
| `cubora.warp` | Use /warp and /warps | `/warp` `/warps` |
| `cubora.workstations` | Open workstations by command | `/smithing` `/stonecutter` `/loom` `/cartography` `/grindstone` |
| `cubora.worlds` | Go to the worlds of the server | `/worlds` |

## Operators

| Permission | What it is for | Commands |
|---|---|---|
| `cubora.*` | Everything Cubora offers |  |
| `cubora.activity` | Use /activity to read a player's activity log | `/activity` |
| `cubora.admin` | /cubora <reload/check/report> | `/integrations` |
| `cubora.adminutils.anvil` | Use /anvil |  |
| `cubora.adminutils.enderchest` | Use /enderchest |  |
| `cubora.adminutils.enderchest.others` | Use /enderchest on other players |  |
| `cubora.adminutils.feed` | Use /feed | `/feed` |
| `cubora.adminutils.feed.others` | Use /feed on other players |  |
| `cubora.adminutils.fly` | Use /fly | `/fly` |
| `cubora.adminutils.fly.others` | Use /fly on other players |  |
| `cubora.adminutils.gamemode` | Use /gamemode | `/gamemode` |
| `cubora.adminutils.gamemode.others` | Use /gamemode on other players |  |
| `cubora.adminutils.god` | Use /god | `/god` |
| `cubora.adminutils.god.others` | Use /god on other players |  |
| `cubora.adminutils.hat` | Use /hat | `/hat` |
| `cubora.adminutils.heal` | Use /heal | `/heal` |
| `cubora.adminutils.heal.others` | Use /heal on other players |  |
| `cubora.adminutils.invsee` | Use /invsee | `/invsee` |
| `cubora.adminutils.invsee.modify` | Change items in inventories and ender chests opened with /invsee or /enderchest <player> |  |
| `cubora.adminutils.near` | Use /near | `/near` |
| `cubora.adminutils.repair` | Use /repair | `/repair` |
| `cubora.adminutils.sky` | Set time and weather with /sky | `/sky` |
| `cubora.adminutils.speed` | Use /speed | `/speed` |
| `cubora.adminutils.speed.others` | Use /speed on other players |  |
| `cubora.adminutils.tphere` | Use /tphere | `/tphere` |
| `cubora.adminutils.tpto` | Use /tpto | `/tpto` |
| `cubora.adminutils.workbench` | Use /workbench |  |
| `cubora.announcements` | Use /announcements to see the automatic announcements or send the next one now | `/announcements` |
| `cubora.appeals.review` | Review appeals and be told about new ones | `/appeals` |
| `cubora.arenas.admin` | Build, change, open and delete arenas and stop matches |  |
| `cubora.auction.admin` | Cancel any listing (refunds the bidder) |  |
| `cubora.audit` | Read the staff audit trail | `/audit` |
| `cubora.automation.admin` | Make, change, run and pause automations | `/automation` |
| `cubora.automation.commands` | Write automations, custom commands and menu items that run commands. Whoever has this can make the console run commands |  |
| `cubora.automation.notify` | Get messages for staff from automations, and see when one fails |  |
| `cubora.backpack.large` | A second ender chest page |  |
| `cubora.backups` | Make, list and check backups | `/backup` |
| `cubora.backups.restore` | Delete backups and put one back. Whoever has this can replace all of Cubora's data |  |
| `cubora.ban` | Use /ban and /tempban and see ban notices | `/ban` `/tempban` |
| `cubora.blocklog` | Inspect and look up block history | `/blocklog` |
| `cubora.blocklog.rollback` | Roll back a player's block changes (preview, then confirm) |  |
| `cubora.bundles.admin` | Make reward bundles and give them to players | `/bundle` |
| `cubora.chat.colour` | Use & colours in chat |  |
| `cubora.chatfilter.bypass` | Chat is not filtered |  |
| `cubora.chestshops.admin` | Open, change and remove anyone's chest shop |  |
| `cubora.chestshops.unlimited` | No limit and no price for making chest shops |  |
| `cubora.claims.admin` | Remove anyone's claim with /unclaim (audited) |  |
| `cubora.claims.bypass` | Build and open containers in anyone's claim |  |
| `cubora.claims.unlimited` | No limit on claimed chunks |  |
| `cubora.clans.admin` | Disband, restore and rename teams, and set their leader |  |
| `cubora.combatlog.bypass` | Leave or teleport in the middle of a fight |  |
| `cubora.crates.admin` | Give crate keys |  |
| `cubora.customcommands.admin` | Make and change custom commands | `/customcommand` |
| `cubora.datamove` | Bring in homes, warps and money from other plugins and export everyone's. Whoever has this can overwrite balances | `/datamove` |
| `cubora.eco` | Use /eco | `/eco` |
| `cubora.eco.log` | Use /ecolog | `/ecolog` |
| `cubora.factions.admin` | Disband factions, take land and set power |  |
| `cubora.factions.bypass` | Build on every faction's land |  |
| `cubora.freeze` | Use /freeze, and see every freeze staff start or end | `/freeze` |
| `cubora.gameevents.admin` | Plan, start, end and call off server events and set their rewards |  |
| `cubora.groups.admin` | Make permission groups and decide what they allow. Without operator rights only what they have themselves |  |
| `cubora.groups.give` | Give and take permission groups. Without operator rights only groups whose permissions they have themselves |  |
| `cubora.health` | See how the server is doing with /health | `/health` |
| `cubora.hearts.admin` | Set hearts and revive players |  |
| `cubora.homes.bypass-worlds` | Set homes in worlds listed under gameplay.homes.blocked-worlds |  |
| `cubora.homes.unlimited` | No home limit |  |
| `cubora.hub.admin` | Build and change the hub and its figures |  |
| `cubora.islands.admin` | Make the island world and delete islands |  |
| `cubora.islands.bypass` | Build on every island |  |
| `cubora.joinguard` | Close the server for players who were never here, and open it again | `/joinguard` |
| `cubora.kick` | Use /kick | `/kick` |
| `cubora.kit.*` | Every kit |  |
| `cubora.kit.bypass-cooldown` | Ignore kit cooldowns and one-time limits |  |
| `cubora.kit.bypass-rank` | Claim kits whatever rank they ask for |  |
| `cubora.kit.free` | Kits cost nothing |  |
| `cubora.kit.manage` | Change what is in kits with /kit set, add, remove and join |  |
| `cubora.kitreset` | Use /kitreset to let a player claim a kit again | `/kitreset` |
| `cubora.lives.admin` | Set lives |  |
| `cubora.login.code` | Make a code with which a player chooses a new password |  |
| `cubora.manhunt.manage` | Start and stop a Manhunt and choose who runs |  |
| `cubora.menus.admin` | Make and change custom menus |  |
| `cubora.messages` | Look up Cubora's messages and load your own wording again | `/messages` |
| `cubora.mines.admin` | Make and change mines, and set mine ranks |  |
| `cubora.mod.exempt` | Cannot be muted, warned or frozen by staff |  |
| `cubora.mute` | Use /mute | `/mute` |
| `cubora.ops.alerts` | Get warnings about lag, backups and security in the game |  |
| `cubora.plots.admin` | Make the plot world and manage any plot |  |
| `cubora.plots.bypass` | Build on every plot |  |
| `cubora.privacy.admin` | Decide requests about personal data and write copies of it | `/datarequests` |
| `cubora.profiles` | Look at, edit, apply and undo server profiles | `/profiles` |
| `cubora.protection` | Use /protection to see what spawn protection stops | `/protection` |
| `cubora.protection.bypass` | Build, break and use blocks inside the spawn protection zone |  |
| `cubora.punishments` | Use /punishments to read a player's record | `/punishments` `/modhistory` |
| `cubora.punishments.revoke` | Use /punishments revoke to lift a mute or warning by its number |  |
| `cubora.pvp.bypass-cooldown` | Skip the /pvp toggle cooldown |  |
| `cubora.pvp.others` | Set another player's PvP with /pvp <on/off> <player>, ignoring cooldowns |  |
| `cubora.reports.staff` | Review reports and be told about new ones | `/reports` |
| `cubora.roleplay.admin` | Clear offensive characters |  |
| `cubora.rtp.free` | Random teleport costs nothing |  |
| `cubora.security` | Look at staff access, staff actions and warnings, and tick them off | `/security` |
| `cubora.setspawn` | Use /setspawn | `/setspawn` |
| `cubora.settings` | Use /settings: switch features, change their settings and those of your Discord server | `/settings` |
| `cubora.setup` | Use /setup: run the Minecraft setup wizard and apply presets | `/setup` |
| `cubora.sheep.manage` | Start and stop a round of hide among the sheep |  |
| `cubora.social.ignore.exempt` | Cannot be ignored (staff) |  |
| `cubora.social.msg.bypass` | Message players who turned messages off or ignore you |  |
| `cubora.social.nick` | Set your own nickname | `/nick` |
| `cubora.social.nick.colour` | Use & colours in nicknames |  |
| `cubora.social.nick.others` | Set other players' nicknames |  |
| `cubora.social.socialspy` | Use /socialspy | `/socialspy` |
| `cubora.sounds` | See and send the server's own sounds | `/sounds` |
| `cubora.staff.chat` | Read and write staff chat | `/staffchat` |
| `cubora.staff.maintenance` | Use /maintenance | `/maintenance` |
| `cubora.staff.maintenance.bypass` | Join while maintenance is on |  |
| `cubora.staff.restart` | Use /restartwarn | `/restartwarn` |
| `cubora.staff.vanish` | Use /vanish | `/vanish` |
| `cubora.staff.vanish.see` | See vanished staff |  |
| `cubora.staff.whitelist` | Review whitelist requests and be told about new ones | `/wlrequests` |
| `cubora.teleport.bypass-cooldown` | Ignore teleport cooldowns |  |
| `cubora.teleport.bypass-warmup` | Teleport without the warm-up |  |
| `cubora.teleport.bypass-worlds` | Teleport into worlds listed under gameplay.teleport.blocked-worlds |  |
| `cubora.teleport.unsafe` | Skip the safe-destination check |  |
| `cubora.trade.bypass-distance` | Trade from any distance |  |
| `cubora.troll` | Prank players with /troll | `/troll` |
| `cubora.twist.admin` | Choose and draw the funny twist of a world |  |
| `cubora.unban` | Use /unban | `/unban` |
| `cubora.unfreeze` | Use /unfreeze | `/unfreeze` |
| `cubora.unmute` | Use /unmute | `/unmute` |
| `cubora.warn` | Use /warn, and see every warning staff issue | `/warn` |
| `cubora.warp.*` | Use every warp when warps ask for their own permission, cubora.warp.<name> |  |
| `cubora.warp.set` | Create, move and delete warps | `/setwarp` `/delwarp` |
| `cubora.worldrules` | See the rules of each world | `/worldrules` |
| `cubora.worlds.admin` | Make, change and remove worlds |  |

## Nobody, until you give it

| Permission | What it is for | Commands |
|---|---|---|
| `cubora.bounty.exempt` | Nobody can place a bounty on you |  |
| `cubora.troll.exempt` | Can't be pranked |  |
