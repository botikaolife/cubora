# Privacy

Cubora is an app for running your own Minecraft server. There is no Cubora account and no Cubora server: the project receives nothing about you, your server or your players. The app has no adverts and no statistics.

## What stays on your computer

Your worlds, backups, settings, sounds you recorded and the data of the players on your server. The Discord bot token is stored encrypted by Windows, macOS or the key ring of your Linux desktop, or, if there is no key ring, in a file only your user can read. The microphone is used only while you record a sound.

## Who the app talks to

Only when a feature needs it. Like any website, they see your internet address.

| Service | What for |
|---|---|
| papermc.io, adoptium.net (azul.com when it is down) | Downloading the Minecraft server and Java |
| github.com | Updates, and the programs of playit and Cloudflare |
| modrinth.com | Searching and downloading plugins |
| Mojang | Player names, skins and signing in to your server. The launcher also asks for the skin of a name you type |
| discord.com | Your own bot, if you connect one. It passes chat and events between your server and your Discord. The launcher also gets the bot's pictures from cdn.discordapp.com |
| mc-heads.net | Pictures of player heads on Discord. Discord loads them from a link with the skin, id or name of the player; your computer does not |
| Cloudflare (trycloudflare.com) and ntfy.sh | Phone control, only while From anywhere is on. Both see addresses and that something is sent; the content is encrypted |
| botikaolife.github.io | The page your phone opens for that. GitHub hosts it and sees the phone's address, not the code or your keys |
| playit.gg | The address for friends, only if you ask for one. The game traffic goes through it |
| Google | Only if you sign in to share a server through Google Drive. The app keeps your email address, name and sign-in on your computer, and sees only the files it made or you chose for it. The shared file holds the server, the name of whoever runs it and the address to join at; you decide who gets in |

A resource pack is downloaded from the address you typed. Plugins you add yourself can contact others.

## Players on your server

You run the server, so you decide what is kept about its players. With the feature **Password login** the passwords of your players are saved with the server, only in a scrambled form that can't be turned back. With the feature **Skins**, and only while online mode is off, the server asks Mojang for the skin that belongs to the name of a player who joins. With the feature **Personal data** they can see and delete what the Cubora plugin stores about them.

## Deleting everything

Delete your servers' folders (normally in `Cubora` in your user folder) and uninstall the app. Also delete the launcher's folder in your app data. Take away access at Discord, playit.gg and Google in your account there.

Questions: [open an issue](https://github.com/botikaolife/cubora/issues). Issues are public, so leave out personal data.
