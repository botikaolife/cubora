# Cubora Launcher

An app for Windows, macOS and Linux that sets up Minecraft servers with Cubora and its Discord bot on your own computer. You don't need to know anything about servers.

If your server is at a hosting provider, you don't need the launcher, only the plugin: see [INSTALL.md](../INSTALL.md).

## What you need

- 64-bit Windows 10 or newer, macOS, or Linux
- 8 GB of memory, better 16 GB if you play on the same computer
- About 2 GB of free disk space, more as the world grows
- Minecraft: Java Edition for everyone who joins

## Install it

The app is not signed with a paid certificate, so Windows and macOS warn about it. Only go on if you downloaded it from this repository; `launcher-checksums.txt` beside the download has the checksums.

- **Windows:** open the `.exe` you downloaded. At "Windows protected your PC" press **More info**, then **Run anyway**. No such button? See [Smart App Control](#if-smart-app-control-blocks-it).
- **macOS:** the download is coming soon. When it is there: open the `.dmg` (`arm64` for Apple chips, `x64` for Intel) and drag the app to Applications. If macOS refuses to open it, go to System Settings, Privacy & Security, and press **Open Anyway**.
- **Ubuntu, Debian, Mint:** open the `.deb` you downloaded, or use `sudo apt install ./` and its name.
- **Other Linux:** make the `.AppImage` executable and open it.

### If Smart App Control blocks it

Some Windows 11 computers have **Smart App Control**. It blocks Cubora completely, and there is no **Run anyway**.

**Why:** it stops programs that Microsoft does not know well and that have no digital signature. A signature shows who made a file and that nobody changed it. Cubora does not have one yet. Windows has [no way to allow just one app](https://support.microsoft.com/windows/smart-app-control-faq-285ea03d-fa88-4d56-882e-6698afdb7003).

You have two choices:

- **Leave it on.** This is the safer choice, but this version then does not run on your PC. There is no signed version yet.
- **Turn Smart App Control off for now.** Before you do, know that:
  - It protects your **whole PC**, not only from Cubora. While it is off, other unknown programs are not stopped by it either. Microsoft Defender goes on working.
  - It has to stay off as long as you use this version, not only while you install it.
  - **You may not be able to turn it back on.** With recent Windows 11 updates you can, in the same place. On an older Windows 11 only a reset or a new installation of Windows brings it back, so install all Windows updates first.

To turn it off: open **Windows Security**, then **App & browser control**, **Smart App Control settings**, and choose **Off**. Then open the `.exe` again. When you stop using this version, or there is a signed one, turn it back on there.

On a school or work computer, ask whoever looks after it.

## Set up a server

1. Choose **Make a new server**.
2. Choose **One survival world**, which is normal survival, or **Lobby with game modes** such as Skyblock, Lifesteal or creative. Players arrive in the lobby and choose where to go.
3. Add what you like. A new server is plain Minecraft until you switch on a group, such as Basics (homes, warps) or Money, or single features. Everything can be changed later.
4. Enter your Minecraft name, the one you play with. You become the operator.
5. Connect a Discord bot, or skip it. The app shows how to make one.
6. Choose the folder and memory, read and accept the Minecraft EULA, press **Install**, then **Start**.

Extra worlds are made at the first start, which then takes some minutes.

**The Owner rank:** with **Ranks** switched on (the `groups` feature), the player who runs the server is shown as `[Owner]` in the player list and in chat. It only shows who you are; what you may do comes from being operator. The server knows you by `/settings set groups.owner <your name>`, which you can also type yourself in the console, without the `/`. `/group take <name> owner` takes it away again.

The menu has **Home** on top, then three parts that fold open and closed: **Game** (Worlds, Features, Plugins), **Friends** (Players, How friends join, Share, Discord bot) and **Server** (Console, Backups, Server settings with the updates). The starter kit opens from the Features page.

While the server is on, **What each world costs** on the home page shows for every world the players, loaded chunks, creatures and items, and who has the most around them. The percentages are an estimate, as Minecraft does not measure worlds or players.

After the setup, the **Players** page decides who may join and who is an operator. **Features** and **Server settings** count for the whole server. The **Worlds** page has what belongs to one world: time, weather, rules and which features work there. You also add worlds there.

On the same computer you join with the address `localhost`.

## Let friends join

Press **Get an address** on the Home page. It comes from [playit.gg](https://playit.gg), a free service that carries the connection. The first time, your browser opens a page there:

1. Press **Create account**, or **Sign in** if you have one. Any email address of yours works, and a new password with at least 8 characters. It does not have to be the address you use for Minecraft, Discord or Google.
2. Press **Continue**, then **Add Agent**. The agent is this computer.
3. Go back to the launcher. Whatever playit.gg shows after that, you do not need it.

Then the address is on the Home page after **IP:**. Press it to copy it, and send it to your friends. They choose Multiplayer, Add Server in Minecraft and paste it.

- You sign in only once. The address stays the same, and another server gets its own with one click.
- It works while the server is on. You need no router settings, and your friends do not see your home address.
- Only people you allow on the Players page can join, unless you switched that off.
- **How friends join** has the switch to close the server to the internet again, and the ways without playit.gg: on the same Wi-Fi, or through your router.
- playit.gg belongs to someone else and has its own terms. As a guest there you can lose the address, so make it an account.

## Phones and consoles (Bedrock)

Minecraft on phones, tablets, Windows ("Bedrock edition") and consoles is another program than Java edition. Press **Get a Bedrock address** on the Home page, or switch **Phones and consoles** on under **How friends join**. The launcher installs [Geyser and Floodgate](https://geysermc.org), which let those players in without a Java account.

- **Same Wi-Fi:** they add a server with this computer's address and port `19132`.
- **From elsewhere:** first get an address as above. Then, once: on playit.gg open the address of type **Minecraft Bedrock (NetherNet)**, press **Configuration help**, choose **Geyser**, **Copy**, and paste it into the launcher. They then use that address with port `19132`.
- **Who may join:** with "only people I allow" on, add them on the Players page with a dot before their Xbox name, like `.Steve`, and start the server.
- **Password login:** they are not asked for a password, their Xbox account vouches for them.

**What does not work**

- **Xbox, PlayStation, Switch:** Minecraft there has no Add Server button. Ways around it exist (a second Microsoft account that invites them as a friend, or changing the console's network settings), but the launcher sets up neither.
- Recorded game sounds are a Java resource pack; Bedrock players hear the usual ones.
- playit.gg calls its NetherNet addresses experimental.

## Online mode and password login

Under **Server settings**, **Accounts and passwords**, you can switch online mode off. Minecraft then no longer checks who somebody is, so anyone can join under anyone's name. The launcher says so and offers **password login**:

- At the first join a player types `/register <password>`, and `/login <password>` at each later join, in the lobby or, on a server with one world, right there. Until then they can't move, use anything or type other commands. Nobody else sees what they type.
- **Operators register like everyone, but their rights wait**, or a stranger could take their name first and run the server. Make them an operator again on the **Players** page (or `op <player>` in the console) once you know it is them.
- **Forgotten?** On the **Players** page press **Password code** while the server is on. The player types `/login <code>` and then `/register <new password>`. A code works once, for an hour. In the console it is `/password code <player>`.
- Everyone else can choose a password for a name that has none yet, also for the name of a friend who played before. If you don't want that, switch on `login.code-for-known` under Features, Password login.
- With `/password` players change their password. They can also choose one before you switch online mode off.
- Who played here while accounts were checked keeps their things, rights and place on the list, as long as password login is on. If you later switch online mode on again, those who first joined without it start from the beginning.
- After five wrong passwords the name has to wait, from one minute up to 15.

**What it protects, and what it doesn't.** Passwords are only saved in a scrambled form (a salted PBKDF2 hash) that can't be turned back. They are not written to the console, the log or Discord. But the scrambled form is part of the server, so when you [share the server](#share) it is on the computer of every friend who runs it, and in every copy and backup. They could guess short passwords with it, give anyone a new password, or change the server so that it writes down what is typed. So only share it with people you trust, and use a password that you use nowhere else.

## Bring in a server you have

Turn the old server off, choose **Bring in a server you have** and point to its folder, the one with the file `server.properties` in it. **In one file** takes a `.zip` or `.tar.gz` instead, such as a backup you downloaded from a hosting provider.

- You get a copy with the worlds, plugins, players and settings. The old folder is not changed.
- The launcher finds out the Minecraft version and stays on it unless you choose a newer one. Worlds can't go back to an older version.
- Cubora is added with every extra switched off, so the server plays as before. If it had Cubora already, its settings stay.
- The copy uses the normal port 25565, not the address a hosting provider gave it.
- Mods for Fabric or Forge don't run on Paper. The launcher warns you when it finds some.

## Share

If Google Drive, OneDrive or Dropbox is installed, **Put it in my …** makes the folder there for you. Then share that folder with your friend in that app.

This page gives the open server to others, in three ways.

**Let a friend run it too.** You and your friends run the same server and world, whoever is at the computer.

1. Enter the email address of your friend's Google account and press **Invite**. The first time, your browser asks you to sign in with Google. The server may stay on meanwhile.
2. Google sends your friend an email. They install the launcher, choose **Something from a friend**, **Join with Google**, sign in with that address and choose the server on the page of Google. The Share page shows these steps too, with a button to copy them for your friend.
3. From then on both of you just press **Start**. The newest world comes and goes by itself.

- Only one computer runs the server at a time. The launcher fetches the newest world before a start and uploads yours after a stop, by itself, also when you close the launcher. The Home and Share pages show how far it is. Leave the computer on until it is done; with a slow connection a large world takes a while.
- While a friend runs it, you see who, and the address to join at if they have one from **Get an address**. The address belongs to a computer, so it changes with whoever runs the server.
- If a computer goes off without giving the world back, the others can go on after 15 minutes, with the last world that was shared. The world is also saved for the others every 30 minutes while someone plays.
- If two computers did run it at once, the launcher notices. Nobody's world is overwritten: you choose which one stays, and the other is kept.
- Only do this with people you trust. Whoever runs the server has all of its files. The bot token does not travel, so the bot is online while you run the server.
- The world is one file in the Google Drive of the one who invited. It holds the two newest worlds, so it needs room for both.

**Without Google sign-in** the same works through a folder that Google Drive, OneDrive, Dropbox or Syncthing keeps the same on both computers. Share an empty folder there with your friends, let them edit it, and choose it on the Share page; they choose it under **Something from a friend**. Wait until its app has finished syncing before you switch the computer off. If the Share page does not show Google, this is the way to use.

**Give someone the same setup.** A code or a small file for someone who wants a server like yours, new and empty. It holds the features, the kinds and names of the worlds, their rules, and the settings you changed. It never holds the bot token, players, addresses or anything you built. Your friend chooses **Add a server**, **Something from a friend**. Other plugins are only named, because each has its own terms.

**Move this server.** One zip with the worlds, plugins, players and settings, for another computer or a hosting provider; the page shows the steps. The bot token and passwords for remote control are not in it.

## How much room a server takes

A new, empty server is about 260 MB: Paper and the Minecraft server it is built from take about 220 MB (they are needed to start), Cubora 35 MB and the world less than 10 MB. Geyser and Floodgate for phones, more worlds and backups come on top, and worlds grow as players explore. Java, about 190 MB, is there once for all servers, and so is a copy of Paper that makes the next server quicker to set up. What is uploaded for friends leaves out Paper, Java, backups and logs.

## Several servers

With one server, the launcher opens it at once. With several it asks which one. **All servers**, at the top of the menu, brings you back to the list. Servers can be on at the same time if each has its own port under Server settings. **Take off** on that page removes a server from the list and leaves its folder alone.

## Looks and the Developer page

The **Launcher** page (also under **Themes** before a server is open) has six themes: dark, fully black, ocean, nether, end and light. The **Developer** page, under Server in the menu, has technical details of the server, its warnings and errors, its folders and links to the developer documents.

The memory slider suggests an amount for your number of players, from [measurements with test players](PERFORMANCE.md).

The home page shows whether the server is on, its Minecraft version, how many play, how fast it runs (20 ticks a second is full speed), its memory out of what it may use, the share of the processor, and the addresses. You can make someone who is playing an operator there. Time, weather and the game rules of a server with one plain world are on the **Worlds** page.

Every server on one computer has the same address; the port, the number after the colon, tells them apart. If you start a server while its port is taken, the launcher offers to stop the other server or to move this one to a free port.

## Updates

On Windows and Linux, **Update the launcher** (on the Launcher page, under Server settings, or from the list on the home page) downloads only the parts that changed, then closes the launcher and opens the new one. Stop your servers first. On Linux the `.deb` asks for your password and downloads the whole file. A Mac can't do this yet: download the new file. The Windows installer is not signed, so Smart App Control can block an update the same way as a first install.

## Desktop widget

On the **Home** page, switch on **Desktop widget**. A small window shows the server's name, whether it is on, who plays, the memory it uses, the IP (the one for friends, or the one on your Wi-Fi until there is one) and the Bedrock address. Drag it where you like; it stays there. On Windows it is on until you switch it off; elsewhere you switch it on yourself. It closes with the launcher.

On Windows it belongs to the desktop: it is above your wallpaper, also a moving one from [Wallpaper Engine](https://www.wallpaperengine.io) or [Lively](https://github.com/rocksdanister/lively), and it stays when you show the desktop (Win+D). Your other windows cover it, unless you switch on **Keep it above other windows**.

Version 1.0.0-beta.2 had widget wallpapers instead, which took the place of your own. The launcher removes them; choose your own wallpaper again if you used one.

## Phone control

Your phone as a remote for your servers. The server still runs on the computer, which has to be on, with the launcher open.

1. On the Home page press **Show the QR code** under **Control from your phone**. It is also in the menu under **Server**, **Phone control**. If Windows asks whether the launcher may use the network, allow it for private networks.
2. To use it outside your home too, switch on **From anywhere** and wait for **Ready**.
3. Scan the code (**Show the QR code** makes a new one) with the camera of the phone. Without From anywhere the phone has to be on the same Wi-Fi.
4. In the menu of the browser choose **Add to Home Screen** (on an iPhone it is under Share). It then opens like an app. For Android there is also a real app: [download `Cubora-Phone.apk`](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Phone.apk), open the file and allow your browser to install apps when Android asks (the page you reach with the code has the same button, **Get the Android app**). Then scan the code and tap **I have the app: open in it**. The app needs From anywhere. It does not update by itself: tap **Look for an update** on its first page. iPhones only allow apps from Apple's store, so there it is the home screen.

What is on the phone:

- **Home:** how the server is, start, stop, backup, and actions of your own. **Edit** adds one or changes one: time or weather, a text in the chat or on every screen, items, effects, sounds, the server itself, waiting, or any command, up to ten in a row. All phones share the actions of a server.
- **Players:** tap a name to teleport, heal, feed, change the game mode, kick or ban. Pranks are there when their feature is on.
- **World:** time, weather, difficulty and rules, for each world.
- **Performance:** speed (20 ticks a second is full speed), processor, memory and players over the last two hours, and which world costs the most. Hold a finger on a line to read a moment. The launcher measures only while a phone is paired.
- **More:** the pages of the launcher in a form that fits the phone.
- **Only on the computer:** setting up a server, connecting or removing the bot, building the Discord server, sharing, an address from playit.gg, inviting people, and everything that needs a file from the computer.
- Messages about who joins, or that the server went off, come while the page is open. A closed page can't notify you.

### Inviting a friend

With From anywhere on, **Make an invitation link** gives you a link for one person and one server. It works once, for a day, and you can take it back. Two kinds:

- **Help:** start, stop, backup, your actions, players (teleport, heal, game mode, kick), worlds and performance. No typed commands, operators, bans, plugins, settings or console, and they see no addresses of your home.
- **Everything with this server:** all you can do on your own phone, but only for this server. That includes commands and plugins, and a plugin can do anything on your computer. Only for someone you trust fully.

It works the other way round too: when the server runs at a friend, they invite you, and both computers are in your app under **My computers**. Remove a phone on the same page at any time.

### How it stays safe

- Only a phone with a code or an invitation gets in, and each works once. Every message between the phone and the launcher is encrypted with a key only those two have, and works only once. What an invited person may do is checked on the computer.
- **From anywhere** downloads [cloudflared](https://github.com/cloudflare/cloudflared), Cloudflare's open source program, and opens a [quick tunnel](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/). Your router stays closed and your address is not shown to the phone. The tunnel's address is new at every start, so the launcher leaves it, encrypted, on [ntfy.sh](https://ntfy.sh), where your phones find it. Both services see that something is sent and from which addresses, but not what. Both are free and promise nothing: now and then it can be away for a while. At home it still works without them if you pair the phone while From anywhere is off.
- The page itself is a small one on GitHub Pages, or in the Android app. It keeps the keys, and runs what each launcher shows in a closed box, so that the computer of a friend can't reach the keys of yours.
- On an iPhone the key is part of the address on the home screen, so don't send that address to anyone.
- At home, without From anywhere, the page comes without https, because browsers accept no certificate for an address at home. Use that only in a network you trust, not in a café or school. Do not open its port in your router.

If the phone says that the launcher does not answer: is the computer on and awake, and the launcher open? Without From anywhere: is the phone on the same Wi-Fi, not on mobile data or a guest network? Your router may have given the computer a new address; then pair the phone again.

## Good to know

- The server and the bot are on while the launcher is open. Closing it saves and stops the server. The computer does not fall asleep while the server runs.
- **Discord bot** builds the Discord server (you see everything first, and old channels go only if you tick them), writes as the bot, and changes its name, pictures and what it is playing.
- **Features > Your Discord** has the channels, roles, welcome, log, AutoMod and more of each Discord server of the bot. The server has to be on, and the bot connected.
- Changes on the Features page work at once while the server runs. While it is off they wait for the next start.
- The bot token is stored encrypted by Windows, macOS or the key ring of your Linux desktop. Without a key ring it is in a file only your user can read. It never goes into the server folder or a backup.
- The key for your playit.gg account is in the launcher's own folder, in a file only your user can read. The playit program runs only while a server with an address is on, or while an address is being made.
- On the **Sounds** page you record sounds of the game yourself, see [SOUNDS.md](SOUNDS.md).
- A backup holds worlds, plugins and settings. Restoring keeps what was there in a folder beside the server. Backups are on the same disk, so copy important ones elsewhere.
- The launcher sends no statistics. It contacts papermc.io (Paper), adoptium.net (Java; azul.com when it is down), discord.com (your bot), playit.gg (only after you asked for an address), Cloudflare and ntfy.sh (only while From anywhere is on), github.com (updates and playit's program), Google (only after you sign in there) and Mojang (the faces on the Players page, asked by account id), when it needs something there. Paper itself also contacts Mojang.

## When something does not work

| Problem | What to do |
|---|---|
| The server does not start | The Console page says why in its last lines |
| "Something else already uses port 25565" | Another Minecraft server is running. Close it, or change the port under Server settings |
| "... is already on, and both use port 25565" | Stop the other server, or give one of them another port under Server settings |
| Friends at home can't join | Allow Java in the firewall, and check that everyone has the same Minecraft version |
| Friends elsewhere can't join | They need the address from the Home page, and it has to say **Friends can join now** |
| "The playit program closed by itself" | A virus scanner may block it. Allow `playitd`, then press **Try again** |
| "You are not whitelisted" | Add the name on the Players page |
| The bot stays offline | Discord bot page, **Check again** |
| The microphone does not work | Windows: Settings > Privacy & security > Microphone, allow desktop apps. Or record with something else and press **Use a file** |
| The AppImage does not open | Use the `.deb`, or start it with `--appimage-extract-and-run` |

More in [TROUBLESHOOTING.md](TROUBLESHOOTING.md).

## Google sign-in

With it, an email address is all it takes to let a friend run a server too. The launcher only asks for the permission `drive.file`, so it can not see anything else in a Drive. That is also why a friend picks the server once on Google's page.

## Work on it

Needs Node.js 22 or newer.

```bash
cd launcher
npm ci
npm run plugin -- /path/to/cubora.jar   # or build the plugin first and leave out the path
npm start
npm test
npm run dist                               # installers for the system you are on, in dist/
```

Windows installers are built on Windows and macOS ones on a Mac; the workflow **Launcher installers** does all three. The code is described in [CODE_MAP.md](CODE_MAP.md).
