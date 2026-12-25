# Your own sounds

On the launcher's **Sounds** page you play the sounds of the game yourself. It names one, such as the pig, you record your oink, and every pig on your server sounds like you.

## How it works for you

1. Press **Record**, make the sound, press **Stop recording**. **Use a file** takes an mp3, wav or ogg instead, for example a voice message from a friend.
2. Listen to it and press **Keep it**. Silence is cut off, and it is made as loud as the other sounds.
3. If the server is on, press **Send now** once you are done. Otherwise players get the sounds at the next start.

A sound can have up to ten recordings, for example one from each friend. The game picks one by chance each time.

A **Microphone** list chooses which one records. **Hear it in the game first** plays the sound to everyone who is in the game, before you replace it.

## While you play

Type `/sounds record` in the game, or for one sound such as `/sounds record pig`, and the launcher comes to the front with its Sounds page and plays that sound in the game first (your own recording, once you replaced it). This needs `cubora.sounds` (operators) and works only on the computer where the launcher runs the server. A plugin cannot open a window on anyone else's computer: friends who play from their own PC have no recording window. They can send you an audio file for **Use a file**, or record on your computer.

**Say something live:** while the server runs, **Record and play** on the Sounds page records you and plays it to everyone at once. A shortcut for it can be switched on there; it is off at first. Players see the loading screen for a few seconds, because Minecraft fetches the sound first.

## How it works for players

Minecraft asks at joining whether to download the server's resource pack. Whoever presses **Yes** hears the sounds, only on this server. Whoever pressed No is not asked again: in the server list, choose the server, press **Edit** and set **Server Resource Packs** to **Enabled**. With `sounds.required` nobody can play without them.

Players need nothing else. The pack comes through the same address and port as the game.

## Good to know

- Recordings are in `plugins/Cubora/sounds` in the server's folder. They are in backups and move along with the server, also to a hosting provider.
- Everyone who joins gets the recordings on their computer. Ask people before you use their voice, and do not use music or clips that belong to others.
- The launcher uses the microphone only while you record, and nothing is sent anywhere except to players of your server.
- Before Minecraft 1.20.3 a player can only have one resource pack. If you also set one under Server settings, that one wins and your sounds are not sent.
- Behind a proxy such as Velocity or BungeeCord, and at providers that check what comes through the port, the download can fail. Then put `pack.zip` on the web and set its address: `/settings set sounds.address https://...`. Set it again after a change.
- Without the launcher, any resource pack named `pack.zip` in that folder works: switch on the module `sounds`, then `/sounds reload`.

## For developers

- `launcher/src/main/core/sound-list.json` has the sounds that can be recorded, one line each. The first event has to exist since Minecraft 1.20.1; add events of newer versions after it. `subtitle` is only needed where Minecraft's own subtitle has another name than the first event.
- `core/sounds.js` trims, encodes to Ogg Vorbis (the only format Minecraft plays) and builds the pack.
- In the plugin, `PackDoor` stands first on each new connection. It answers a web request for exactly this pack, and steps aside for everything else.
