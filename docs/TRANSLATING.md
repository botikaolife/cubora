# Translate Cubora

Cubora comes in English. Every language is one folder in [`translations/`](../translations), and adding a language is adding a folder. Nobody has to touch the code.

| File | What it translates | Lines |
|---|---|---|
| `launcher.yml` | The desktop launcher and its widget | about 1,500 |
| `minecraft.yml` | What players and staff read in the game | about 3,000 |
| `discord.yml` | What the bot writes on Discord | about 2,600 |

**You don't have to do it all.** A line you leave as `""` stays in English. A few hundred lines are a good first pull request, and the next person can continue.

## Translate with only a web browser

You need a free account on [github.com](https://github.com/signup). Nothing to install.

1. **Say which language you take**, so two people don't do the same one: open a ticket on the [Cubora Discord](https://discord.gg/YEbB3juR5r).
2. **Find your language code**: `hu` Hungarian, `de` German, `es` Spanish, `fr` French, `pl` Polish, `pt_br` Brazilian Portuguese. Use small letters.
3. **Make your copy of the project**: open [github.com/botikaolife/cubora](https://github.com/botikaolife/cubora), click **Fork** (top right), then **Create fork**.
4. **Copy the English list**: open [`translations/en/launcher.yml`](../translations/en/launcher.yml) and click the **Copy raw file** button (two squares, above the text).
5. **Make your file**: go back to your fork (`github.com/YOUR-NAME/cubora`). Click **Add file**, then **Create new file**. In the name box type `translations/hu/launcher.yml`, with your code instead of `hu`. Paste.
6. **Translate** the right side of the lines. Write your language's own name in the first one:
   ```yaml
   "@language": "Magyar"
   "Continue": "Tovább"
   "Stop {1}": "{1} leállítása"
   "Start": ""
   ```
7. **Save**: click **Commit changes…**, then **Commit changes** again.
8. **Send it to us**: at the top of your fork click **Contribute**, then **Open pull request**, then **Create pull request**. Write which language it is. A pull request is a request to take your changes into the project; we read it and add it.

To continue later, open your file in your fork, click the pencil, save, and it joins the same pull request while it is still open. `minecraft.yml` and `discord.yml` go into the same folder in the same way.

Big files can be slow in the browser. You can also **Download raw file**, translate it in any plain text editor (not Word), and put it back with **Add file**, **Upload files** inside your `translations/hu` folder. Save it as UTF-8.

## Rules

- Change only the right side. The left side is the English text and must stay exactly as it is.
- Keep `{1}`, `{2}` and so on. They become names and numbers. You may move them.
- Keep commands such as `/home`, and `&a` colour codes.
- A quote inside a text is written `\"`, and a new line `\n`.
- Only translate into a language you speak well.

## See it

- **Launcher:** choose your language at the first start, or on the **Launcher** page. A new language is in the list from the next launcher release after it is added.
- **Minecraft:** `/settings set language.enabled on`. Every player then sees the language of their own game.
- **Discord:** `/settings set language.discord hu` (empty = `language.default`). The console stays English.

## Your own wording on your server

To change a text only on your server, or to try a translation without building anything:

1. Find it: `/messages find teleport`.
2. Put it in `plugins/Cubora/lang/en.yml` (or `hu.yml` and so on):
   ```yaml
   "You claimed this chunk ({1}). /trust <player> lets friends build.": "&aYours now! &7Friends can build after /trust."
   ```
3. `/messages reload`. Mistakes are named in the console and only that line is skipped.

What players write is never translated.

## For developers

The text itself is the key, so code is written in English as usual. After changing texts run `python3 tools/list-messages.py` (plugin and bot) and `npm run texts` in `launcher/` (launcher). The launcher translates everything that goes through `h()`; use `raw()` for names and console lines. The bot's texts are translated as they are sent (`DiscordWords`).
