# Permissions

Made by `tools/list-permissions.py` from `plugin.yml`.

Give these with any permission plugin, for example LuckPerms. "Everyone" means that players have it from the start;
"operators" means that only operators have it until you give it to someone. A switched off feature refuses its commands
to everyone, whatever they may do.

## Give these to few people

| Permission | Whoever has it can |
|---|---|
| `minecord.*` | everything below |
| `minecord.admin` | reload, checks and reports |
| `minecord.settings` | switch every feature on or off and change its settings |
| `minecord.setup` | switch many features at once |
| `minecord.eco` | create and remove money |
| `minecord.automation.commands` | make the console run commands |
| `minecord.backups.restore` | replace all of Cubora's data |
| `minecord.datamove` | overwrite balances, homes and warps, and export everyone's |
| `minecord.privacy.admin` | read and delete a player's data |

## Everyone

| Permission | What it is for | Commands |
|---|---|---|
| `minecord.achievements` | See achievements | `/achievements` |
| `minecord.appeal` | Use /appeal | `/appeal` |
| `minecord.arenas` | Play in arenas and duel other players | `/arena` `/duel` |
| `minecord.auction` | Browse the auction house | `/ah` |
| `minecord.auction.buy` | Buy and bid on the auction house |  |
| `minecord.auction.sell` | List items on the auction house |  |
| `minecord.back` | Use /back | `/back` |
| `minecord.back.death` | /back also returns to the place you died |  |
| `minecord.backpack` | Use a backpack | `/backpack` |
| `minecord.balance` | Check your balance and history, see /baltop | `/balance` `/baltop` `/transactions` |
| `minecord.balance.others` | Check other players' balances |  |
| `minecord.bank` | Use the bank | `/bank` |
| `minecord.banknote` | Write banknotes with /withdraw | `/withdraw` |
| `minecord.banknote.redeem` | Cash banknotes by right-clicking them |  |
| `minecord.bounty` | List and check bounties | `/bounty` |
| `minecord.bounty.claim` | Collect bounties by killing their target |  |
| `minecord.bounty.set` | Place and cancel bounties |  |
| `minecord.chat.channel` | Switch between global and local chat | `/channel` |
| `minecord.chestshops` | Buy from and sell to chest shops | `/chestshop` |
| `minecord.chestshops.create` | Make chest shops |  |
| `minecord.claims` | Claim land and manage your claims | `/claim` `/unclaim` `/trust` `/untrust` `/claims` `/claimflag` |
| `minecord.clans` | Join and run a clan | `/clan` |
| `minecord.crates` | See crates, odds and keys | `/crate` |
| `minecord.crates.open` | Open crates |  |
| `minecord.daily` | Claim the daily reward | `/daily` |
| `minecord.events` | See Discord events in Minecraft and answer them | `/events` |
| `minecord.factions` | Join and run a faction | `/faction` |
| `minecord.friends` | Have friends with /friend | `/friend` |
| `minecord.gameevents` | See and take part in server events | `/gameevent` |
| `minecord.groups` | See your own permission groups | `/group` |
| `minecord.hearts` | See hearts | `/hearts` |
| `minecord.hearts.revive` | Revive an eliminated player with your hearts |  |
| `minecord.hearts.withdraw` | Turn a heart into an item |  |
| `minecord.help` | Use /help | `/help` |
| `minecord.homes` | Use /sethome /home /homes /delhome /renamehome | `/sethome` `/home` `/homes` `/delhome` `/renamehome` |
| `minecord.hub` | Go to the hub and use its figures and parkour | `/hub` |
| `minecord.islands` | Have an island | `/island` |
| `minecord.jobs` | Have jobs and earn from them | `/jobs` |
| `minecord.kit` | Use /kit and /kits | `/kit` `/kits` |
| `minecord.link` | Use /link to link your Discord account | `/link` |
| `minecord.lives` | See lives | `/lives` |
| `minecord.lives.give` | Give one of your lives to someone |  |
| `minecord.mail` | Read your mail | `/mail` |
| `minecord.mail.send` | Send mail |  |
| `minecord.manhunt` | Play Manhunt | `/manhunt` |
| `minecord.menus` | Open custom menus | `/menu` |
| `minecord.mines` | Use mines, /rankup and /prestige | `/mine` `/rankup` `/prestige` |
| `minecord.mydata` | See, copy or ask to delete your own data | `/mydata` |
| `minecord.parties` | Start and join parties | `/party` |
| `minecord.pay` | Use /pay | `/pay` |
| `minecord.plots` | Claim and use plots | `/plot` |
| `minecord.profile` | Use /profile /stats /playtime /seen | `/profile` `/stats` `/playtime` `/seen` |
| `minecord.profile.others` | Look at other players' profile and stats |  |
| `minecord.pvp` | Use /pvp to turn your own PvP on or off | `/pvp` |
| `minecord.quests` | Do daily quests | `/quests` |
| `minecord.ranks` | Use /ranks | `/ranks` |
| `minecord.report` | Use /report | `/report` |
| `minecord.roleplay` | Characters, /ooc, /emote and /roll | `/character` `/ooc` `/emote` `/roll` |
| `minecord.rtp` | Use /rtp | `/rtp` |
| `minecord.season` | See and claim the season track | `/season` |
| `minecord.shop` | Open and buy from the server shop | `/shop` |
| `minecord.shop.sell` | Sell items to the server shop | `/sell` |
| `minecord.social.ignore` | Use /ignore | `/ignore` |
| `minecord.social.msg` | Send private messages and use /reply and /msgtoggle | `/msg` `/reply` `/msgtoggle` |
| `minecord.spawn` | Use /spawn | `/spawn` |
| `minecord.tpa` | Send and answer teleport requests | `/tpa` `/tpahere` `/tpaccept` `/tpdeny` `/tpcancel` |
| `minecord.trade` | Use /trade | `/trade` |
| `minecord.twist` | See which funny twist a world has | `/twist` |
| `minecord.unlink` | Use /unlink to remove your Discord link | `/unlink` |
| `minecord.warp` | Use /warp and /warps | `/warp` `/warps` |
| `minecord.worlds` | Go to the worlds of the server | `/worlds` |

## Operators

| Permission | What it is for | Commands |
|---|---|---|
| `minecord.*` | Everything Cubora offers |  |
| `minecord.activity` | Use /activity to read a player's activity log | `/activity` |
| `minecord.admin` | /minecord <reload/check/report> | `/minecord` `/integrations` |
| `minecord.adminutils.anvil` | Use /anvil | `/anvil` |
| `minecord.adminutils.enderchest` | Use /enderchest | `/enderchest` |
| `minecord.adminutils.enderchest.others` | Use /enderchest on other players |  |
| `minecord.adminutils.feed` | Use /feed | `/feed` |
| `minecord.adminutils.feed.others` | Use /feed on other players |  |
| `minecord.adminutils.fly` | Use /fly | `/fly` |
| `minecord.adminutils.fly.others` | Use /fly on other players |  |
| `minecord.adminutils.gamemode` | Use /gamemode | `/gamemode` |
| `minecord.adminutils.gamemode.others` | Use /gamemode on other players |  |
| `minecord.adminutils.god` | Use /god | `/god` |
| `minecord.adminutils.god.others` | Use /god on other players |  |
| `minecord.adminutils.hat` | Use /hat | `/hat` |
| `minecord.adminutils.heal` | Use /heal | `/heal` |
| `minecord.adminutils.heal.others` | Use /heal on other players |  |
| `minecord.adminutils.invsee` | Use /invsee | `/invsee` |
| `minecord.adminutils.invsee.modify` | Change items in inventories and ender chests opened with /invsee or /enderchest <player> |  |
| `minecord.adminutils.near` | Use /near | `/near` |
| `minecord.adminutils.repair` | Use /repair | `/repair` |
| `minecord.adminutils.sky` | Set time and weather with /sky | `/sky` |
| `minecord.adminutils.speed` | Use /speed | `/speed` |
| `minecord.adminutils.speed.others` | Use /speed on other players |  |
| `minecord.adminutils.tphere` | Use /tphere | `/tphere` |
| `minecord.adminutils.tpto` | Use /tpto | `/tpto` |
| `minecord.adminutils.workbench` | Use /workbench | `/workbench` |
| `minecord.announcements` | Use /announcements to see the automatic announcements or send the next one now | `/announcements` |
| `minecord.appeals.review` | Review appeals and be told about new ones | `/appeals` |
| `minecord.arenas.admin` | Build, change, open and delete arenas and stop matches |  |
| `minecord.auction.admin` | Cancel any listing (refunds the bidder) |  |
| `minecord.audit` | Read the staff audit trail | `/audit` |
| `minecord.automation.admin` | Make, change, run and pause automations | `/automation` |
| `minecord.automation.commands` | Write automations, custom commands and menu items that run commands. Whoever has this can make the console run commands |  |
| `minecord.automation.notify` | Get messages for staff from automations, and see when one fails |  |
| `minecord.backpack.large` | A 54-slot backpack |  |
| `minecord.backups` | Make, list and check backups | `/backup` |
| `minecord.backups.restore` | Delete backups and put one back. Whoever has this can replace all of Cubora's data |  |
| `minecord.ban` | Use /ban and /tempban and see ban notices | `/ban` `/tempban` |
| `minecord.blocklog` | Inspect and look up block history | `/blocklog` |
| `minecord.blocklog.rollback` | Roll back a player's block changes (preview, then confirm) |  |
| `minecord.bundles.admin` | Make reward bundles and give them to players | `/bundle` |
| `minecord.chat.colour` | Use & colours in chat |  |
| `minecord.chatfilter.bypass` | Chat is not filtered |  |
| `minecord.chestshops.admin` | Open, change and remove anyone's chest shop |  |
| `minecord.chestshops.unlimited` | No limit and no price for making chest shops |  |
| `minecord.claims.admin` | Remove anyone's claim with /unclaim (audited) |  |
| `minecord.claims.bypass` | Build and open containers in anyone's claim |  |
| `minecord.claims.unlimited` | No limit on claimed chunks |  |
| `minecord.clans.admin` | Disband, restore and rename clans, and set their leader |  |
| `minecord.crates.admin` | Give crate keys |  |
| `minecord.customcommands.admin` | Make and change custom commands | `/customcommand` |
| `minecord.datamove` | Bring in homes, warps and money from other plugins and export everyone's. Whoever has this can overwrite balances | `/datamove` |
| `minecord.eco` | Use /eco | `/eco` |
| `minecord.eco.log` | Use /ecolog | `/ecolog` |
| `minecord.factions.admin` | Disband factions, take land and set power |  |
| `minecord.factions.bypass` | Build on every faction's land |  |
| `minecord.freeze` | Use /freeze, and see every freeze staff start or end | `/freeze` |
| `minecord.gameevents.admin` | Plan, start, end and call off server events and set their rewards |  |
| `minecord.groups.admin` | Make permission groups and decide what they allow. Without operator rights only what they have themselves |  |
| `minecord.groups.give` | Give and take permission groups. Without operator rights only groups whose permissions they have themselves |  |
| `minecord.health` | See how the server is doing with /health | `/health` |
| `minecord.hearts.admin` | Set hearts and revive players |  |
| `minecord.homes.bypass-worlds` | Set homes in worlds listed under gameplay.homes.blocked-worlds |  |
| `minecord.homes.unlimited` | No home limit |  |
| `minecord.hub.admin` | Build and change the hub and its figures |  |
| `minecord.islands.admin` | Make the island world and delete islands |  |
| `minecord.islands.bypass` | Build on every island |  |
| `minecord.joinguard` | Close the server for players who were never here, and open it again | `/joinguard` |
| `minecord.kick` | Use /kick | `/kick` |
| `minecord.kit.*` | Every kit |  |
| `minecord.kit.bypass-cooldown` | Ignore kit cooldowns and one-time limits |  |
| `minecord.kit.bypass-rank` | Claim kits whatever rank they ask for |  |
| `minecord.kit.free` | Kits cost nothing |  |
| `minecord.kit.manage` | Change what is in kits with /kit set, add, remove and join |  |
| `minecord.kitreset` | Use /kitreset to let a player claim a kit again | `/kitreset` |
| `minecord.lives.admin` | Set lives |  |
| `minecord.manhunt.manage` | Start and stop a Manhunt and choose who runs |  |
| `minecord.menus.admin` | Make and change custom menus |  |
| `minecord.messages` | Look up Cubora's messages and load your own wording again | `/messages` |
| `minecord.mines.admin` | Make and change mines, and set mine ranks |  |
| `minecord.mod.exempt` | Cannot be muted, warned or frozen by staff |  |
| `minecord.mute` | Use /mute | `/mute` |
| `minecord.ops.alerts` | Get warnings about lag, backups and security in the game |  |
| `minecord.plots.admin` | Make the plot world and manage any plot |  |
| `minecord.plots.bypass` | Build on every plot |  |
| `minecord.privacy.admin` | Decide requests about personal data and write copies of it | `/datarequests` |
| `minecord.profiles` | Look at, edit, apply and undo server profiles | `/profiles` |
| `minecord.protection` | Use /protection to see what spawn protection stops | `/protection` |
| `minecord.protection.bypass` | Build, break and use blocks inside the spawn protection zone |  |
| `minecord.punishments` | Use /punishments to read a player's record | `/punishments` `/modhistory` |
| `minecord.punishments.revoke` | Use /punishments revoke to lift a mute or warning by its number |  |
| `minecord.pvp.bypass-cooldown` | Skip the /pvp toggle cooldown |  |
| `minecord.pvp.others` | Set another player's PvP with /pvp <on/off> <player>, ignoring cooldowns |  |
| `minecord.reports.staff` | Review reports and be told about new ones | `/reports` |
| `minecord.roleplay.admin` | Clear offensive characters |  |
| `minecord.rtp.free` | Random teleport costs nothing |  |
| `minecord.security` | Look at staff access, staff actions and warnings, and tick them off | `/security` |
| `minecord.setspawn` | Use /setspawn | `/setspawn` |
| `minecord.settings` | Use /settings: switch features, change their settings and those of your Discord server | `/settings` |
| `minecord.setup` | Use /setup: run the Minecraft setup wizard and apply presets | `/setup` |
| `minecord.social.ignore.exempt` | Cannot be ignored (staff) |  |
| `minecord.social.msg.bypass` | Message players who turned messages off or ignore you |  |
| `minecord.social.nick` | Set your own nickname | `/nick` |
| `minecord.social.nick.colour` | Use & colours in nicknames |  |
| `minecord.social.nick.others` | Set other players' nicknames |  |
| `minecord.social.socialspy` | Use /socialspy | `/socialspy` |
| `minecord.sounds` | See and send the server's own sounds | `/sounds` |
| `minecord.staff.chat` | Read and write staff chat | `/staffchat` |
| `minecord.staff.maintenance` | Use /maintenance | `/maintenance` |
| `minecord.staff.maintenance.bypass` | Join while maintenance is on |  |
| `minecord.staff.restart` | Use /restartwarn | `/restartwarn` |
| `minecord.staff.vanish` | Use /vanish | `/vanish` |
| `minecord.staff.vanish.see` | See vanished staff |  |
| `minecord.staff.whitelist` | Review whitelist requests and be told about new ones | `/wlrequests` |
| `minecord.teleport.bypass-cooldown` | Ignore teleport cooldowns |  |
| `minecord.teleport.bypass-warmup` | Teleport without the warm-up |  |
| `minecord.teleport.bypass-worlds` | Teleport into worlds listed under gameplay.teleport.blocked-worlds |  |
| `minecord.teleport.unsafe` | Skip the safe-destination check |  |
| `minecord.trade.bypass-distance` | Trade from any distance |  |
| `minecord.troll` | Prank players with /troll | `/troll` |
| `minecord.twist.admin` | Choose and draw the funny twist of a world |  |
| `minecord.unban` | Use /unban | `/unban` |
| `minecord.unfreeze` | Use /unfreeze | `/unfreeze` |
| `minecord.unmute` | Use /unmute | `/unmute` |
| `minecord.warn` | Use /warn, and see every warning staff issue | `/warn` |
| `minecord.warp.*` | Use every warp when warps ask for their own permission, minecord.warp.<name> |  |
| `minecord.warp.set` | Create, move and delete warps | `/setwarp` `/delwarp` |
| `minecord.worldrules` | See the rules of each world | `/worldrules` |
| `minecord.worlds.admin` | Make, change and remove worlds |  |

## Nobody, until you give it

| Permission | What it is for | Commands |
|---|---|---|
| `minecord.bounty.exempt` | Nobody can place a bounty on you |  |
| `minecord.troll.exempt` | Can't be pranked |  |
