# Features

Everything Cubora can do. Each feature is a module with its own switch: on the launcher's Features page, with `/settings` in the game, or on Discord. Switching one off keeps its data.

Besides these there are [several worlds on one server](WORLDS.md) (module `worlds`) and ready-made server types (`/profiles`).

This page is made by `tools/list-features.py`; don't edit it by hand.

## Basics

What most groups of friends want: homes, a spawn, teleporting, private messages, parties and statistics.

| Feature | What it does | Module |
|---|---|---|
| Homes | Save a place as your home and go back to it: /home. | `homes` |
| Spawn | One meeting point for everyone: /spawn. | `spawn` |
| Teleport to friends | Ask a friend to let you come to them: /tpa. | `tpa` |
| Private messages | Message, reply, ignore and nicknames: /msg. | `social` |
| Parties | Play together in a small group with its own chat: /party. | `parties` |
| Statistics | Play time, kills and more: /stats. | `stats` |

## Free rewards

Kits, a daily reward, quests and crates: what players get for free. Do you want to give things away?

| Feature | What it does | Module |
|---|---|---|
| Starter kits | A set of items for new players, or to claim now and then: /kit. | `kits` |
| Daily reward | Money for coming back every day: /daily. Needs Money. | `rewards` |
| Daily quests | A few new tasks every day: /quests. Needs Money. | `quests` |
| Crates | Open them with keys. The odds are always shown: /crate. Needs Money. | `crates` |

## Travel and items

Warps, random teleport, a bigger ender chest and workstations.

| Feature | What it does | Module |
|---|---|---|
| Warps | Places you choose that everyone can go to: /warp. | `warps` |
| Random teleport | Start somewhere new, far from the others: /rtp. | `rtp` |
| Double ender chest | An ender chest with twice the room: /enderchest. | `backpacks` |
| Workstation commands | Craft, smith and repair anywhere: /craft, /anvil, /smithing. | `workstations` |

## Chat and friends

Friend lists, mail, clans and a nicer chat.

| Feature | What it does | Module |
|---|---|---|
| Friends | A friend list that tells you who is on: /friend. | `friends` |
| Mail | Leave a message for someone who is not on: /mail. | `mail` |
| Clans | Lasting groups with a home, a bank and levels: /clan. | `clans` |
| Nicer chat | Ranks and colours in front of names. | `chat` |
| On-screen panel | A panel at the side of the screen with the name, rank, money and world: /panel. | `panel` |
| Player list and server list | Your own text in the player list and the server list. | `visuals` |
| Announcements | Messages of yours that appear in chat from time to time. | `announcements` |
| Roleplay | For servers that act out a story: everyone plays a character with its own name, talk is only heard nearby, and /roll throws dice. | `roleplay` |

## Money and trading

Earn money, trade with each other and open shops.

| Feature | What it does | Module |
|---|---|---|
| Money | Everyone has a balance and can pay others: /balance. | `economy` |
| Trading | Swap items safely with another player: /trade. | `trade` |
| Server shop | Buy and sell items at fixed prices: /shop. Needs Money. | `shop` |
| Jobs | Earn money by mining, farming or fishing: /jobs. Needs Money. | `jobs` |
| Chest shops | Players sell from their own chests with a sign. Needs Money. | `chestshops` |
| Auction house | Sell to the highest bidder: /ah. Needs Money. | `auction` |
| Bank | Savings with a little interest: /bank. Needs Money. | `bank` |
| Banknotes | Turn money into paper you can hand over. Needs Money. | `banknotes` |
| Bounties | Put a price on someone’s head. Needs Money. | `bounties` |

## Long-term goals

Achievements and seasons to work towards.

| Feature | What it does | Module |
|---|---|---|
| Achievements | Goals to reach once: /achievements. Needs Money. | `achievements` |
| Seasons | A reward track that starts again each season: /season. Needs Money. | `seasons` |

## Protection

Keep builds and items safe.

| Feature | What it does | Module |
|---|---|---|
| Combat log protection | Leaving in the middle of a fight counts as dying. | `combatlog` |
| Land claims | Claim land so others can not build there: /claim. | `claims` |
| Block history | See who broke what, and undo it. | `blocklog` |
| Spawn protection | Only operators build around the spawn. | `protection` |
| World rules | Fighting, hunger, explosions and lost items, set for each world. | `worldrules` |
| Chat filter | Stops bad words, spam and links. | `chatfilter` |
| Join protection | Notices when many strangers join at once. | `joinguard` |
| Password login | Everyone types their own password when they join. For servers with online mode off: /password. | `login` |

## Harder survival

Lifesteal, hardcore lives or factions in your survival world.

| Feature | What it does | Module |
|---|---|---|
| Lifesteal | Every kill takes a heart. Lose the last one and you are out. | `hearts` |
| Hardcore lives | Three lives, then you can only watch. | `hardcore` |
| Factions | Groups fight over land and power: /faction. | `factions` |
| Creative plots | A world where everyone builds on their own plot: /plot. | `plots` |
| Funny twists | Something is different in a world: tiny players, random drops and more: /twist. | `twists` |
| One Block | Start on a single block in the sky that comes back each time you break it. | `oneblock` |
| Manhunt | One runs, the others hunt: /manhunt. | `manhunt` |
| Skyblock | A world where every team grows its own island: /island. | `islands` |
| Prison mines | Mines that refill, and ranks to climb: /mine. | `mines` |
| Lobby | A village where players choose where to go: /hub. | `hub` |

## Games and events

Minigames, events and harmless pranks.

| Feature | What it does | Module |
|---|---|---|
| Minigames | Duels, spleef, TNT run and more in arenas: /arena. | `arenas` |
| Events | Tournaments, treasure hunts and bosses: /gameevent. | `gameevents` |
| Troll commands | Harmless pranks for operators: scary sounds, fake lag, chicken rain: /troll. | `troll` |

## Chaos Modes

The wild modes from videos: hide among the sheep, and sounds you recorded yourself.

| Feature | What it does | Module |
|---|---|---|
| Hide among the sheep | Look like a sheep and don't get found: /sheep. | `sheep` |
| Own sounds | Players hear sounds you recorded, such as your own oink. Record them from the Worlds page. | `sounds` |

## Running the server

Tools for you and your helpers. Useful once strangers play too.

| Feature | What it does | Module |
|---|---|---|
| Operator tools | Fly, heal, look into inventories and more. | `adminutils` |
| Moderation | Mute, warn and freeze players. | `moderation` |
| Helper tools | Become invisible, a chat for helpers, maintenance mode. | `staff` |
| Reports | Players tell you about trouble: /report. | `reports` |
| Appeals | Punished players can ask for another chance. Needs Moderation. | `appeals` |
| Activity log | Who joined, left and died, and when. | `activity` |
| Ranks | Groups such as VIP or Helper with their own rights: /group. | `groups` |
| Server health | Warns you when the server lags. | `health` |
| Backups inside the server | Also makes copies while the server is on. The launcher has its own backups. | `backups` |
| Security check | Who has special rights, and what they did. | `security` |
| Personal data | Players can see and delete what is stored about them. | `privacy` |

## For advanced users

Your own commands and menus, and other plugins.

| Feature | What it does | Module |
|---|---|---|
| Own commands | Make your own commands without programming. | `customcommands` |
| Own menus | Make your own click menus. | `menus` |
| Automation | When this happens, do that. | `automation` |
| Reward bundles | Sets of rewards for commands, menus and automations. | `bundles` |
| Languages | Cubora speaks the language of each player’s game. | `language` |
| Bedrock players | For players who join with Geyser from a phone or console. | `bedrock` |
| Vault | Other plugins can use Cubora’s money. Needs Money. | `vault` |
| PlaceholderAPI | Shares texts with other plugins. | `placeholders` |
| LuckPerms | Uses the groups of LuckPerms. | `luckperms` |
| WorldEdit | Uses its selections for mines and arenas. | `worldedit` |
| WorldGuard | Respects its regions. | `regions` |
| Moving data | Brings homes, warps and money over from other plugins. | `datamove` |
| For programmers | Other plugins can talk to Cubora. | `api` |

## Discord

What the bot does on your Discord server.

| Feature | What it does | Module |
|---|---|---|
| AutoMod | Stops spam, invites and bad words on Discord: /automod. | `automod` |
| Verification | New members press a button before they get in: /verify. | `verify` |
| Role menus | Members pick their own roles with buttons: /rolemenu. | `rolemenus` |
| Tickets | Private channels where members ask for help: /tickets. | `tickets` |
| Log | Writes down what happens on Discord and in the game: /logs. | `logs` |
| Moderation cases | Every punishment on Discord with its reason and notes: /case. | `cases` |
| Raid protection | Notices when many accounts join at once: /antiraid. | `antiraid` |
| Levels | Members gain levels by writing: /rank and /leaderboard. | `leveling` |
| Profiles | A page about each member: /profile. | `profiles` |
| Giveaways | Prizes drawn among those who press a button: /giveaway. | `giveaways` |
| Suggestions | Members propose, you accept or decline: /suggestion. | `suggestions` |
| Starboard | Messages with many stars get a channel of their own: /starboard. | `starboard` |
| Events | Dates with sign-up and a reminder: /event. | `events` |
| Applications | Forms for people who want to help you: /application. | `applications` |
| Voice rooms | Whoever joins the lobby gets a voice room of their own: /voice. | `voice` |
| Server status | A message and channels that show who is on: /statusboard. | `statusboard` |

## Discord and Minecraft

What connects your Discord with the game.

| Feature | What it does | Module |
|---|---|---|
| Shared chat | Minecraft chat and one Discord channel become one conversation: /bridge. | `bridge` |
| Linked accounts | Members connect their Discord and Minecraft names: /link. | `accounts` |
| Shared ranks | Discord roles and ranks in the game follow each other: /ranksync. | `ranksync` |
| Player cards | Everything about a linked player in one place: /player. | `playercards` |
| News from the game | Reports, auctions, achievements and more in channels you choose: /mcfeeds. | `mcfeeds` |
| Private messages | Players choose what the bot tells them about the game: /notify. | `notifications` |
| Discord events in the game | Players see and answer Discord events in Minecraft: /events. | `eventsync` |
| Game events on Discord | Posts events of the game with sign-up buttons: /gameevent. | `eventcast` |
| Clans on Discord | Every clan gets a role and a private channel: /clan. | `clansync` |
| Shared punishments | One history for each person, and bans that count on both sides: /modsync. | `modsync` |
| Appeals on Discord | Banned players can ask for another chance on Discord: /mcappeal. | `mcappeals` |
| Money on Discord | See and send the money of the game: /money. | `discordmoney` |
| Settings on Discord | Change features and worlds of the Minecraft server on Discord: /settings. | `discordsettings` |
| Remote control | Kick, mute, announce and more from Discord: /remote. | `remote` |
| Server health on Discord | Warnings, backups and speed for your staff: /ops. | `opscast` |
| Automations on Discord | Posts and alerts of your automations: /automation. | `autocast` |
| Personal data on Discord | Members see and delete what is stored about them: /mydata. | `mydata` |
