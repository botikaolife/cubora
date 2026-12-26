# Help translate, it takes one file

Cubora comes in English. **Every English text is in one file**, and an AI such as Claude can translate it for you. You need no programming, only a web browser and a free account on [github.com](https://github.com/signup).

## The easy way

**1. Download the file:** open [`translations/en/all.yml`](../translations/en/all.yml) and click **Download raw file** (the arrow that points down, above the text).

**2. Give it to Claude or another AI.** Attach the file and paste this. Put your language where it says `LANGUAGE`:

```text
Translate this file for Cubora, a Minecraft server program, into LANGUAGE.

Every line is "English text": "". Write the translation between the second pair of quotes.
Rules:
- Never change the left side. Copy it exactly, also the spaces and marks in it.
- Keep {1}, {2} and the other {...} parts. You may move them inside the sentence.
- Keep commands such as /home, words in <angle brackets> and [square brackets], colour codes such as &a and §7,
  \n, \" and emoji as they are.
- On the line "@language" write the name of LANGUAGE in LANGUAGE itself.
- Use short, everyday words, and speak to the player informally, as a game does.
- If you are not sure what a text means, leave "". It then stays English.
- Keep the order of the lines and leave none out.

The file is long. Do 300 lines at a time, give them to me as one code block, and wait until I say "next".
```

**Want a shorter job first?** Do the same with [`translations/en/launcher.yml`](../translations/en/launcher.yml) alone (the app on your computer, about 2,000 lines) and name it `launcher.yml`.

**The file is long (about 7,000 lines), so it takes several parts.** Say "next" until it is done and paste each block under the one before in a plain text editor such as Notepad (not Word). You don't have to finish: the launcher's texts come first, then the game's, then Discord's, and whatever is missing or `""` stays English.

**3. Check it.** Read through it, or ask a friend who speaks the language. Check that the first line has your language's name, that nothing on the left changed, and that `{1}` and commands are still there. Save it as `all.yml` (or `launcher.yml`), as UTF-8.

**4. Upload it:**

1. Make a folder on your computer named with your language code and put `all.yml` in it. Codes: `hu` Hungarian, `de` German, `es` Spanish, `fr` French, `pl` Polish, `pt_br` Brazilian Portuguese. Small letters.
2. Open [github.com/botikaolife/cubora](https://github.com/botikaolife/cubora), click **Fork** (top right), then **Create fork**.
3. In your copy open the `translations` folder, click **Add file**, then **Upload files**, and drag your folder (such as `hu`) onto the page.
4. Click **Commit changes**.

**5. Open the pull request** (a request to take your file into the project): at the top of your copy click **Contribute**, then **Open pull request**, then **Create pull request**. Write which language it is, and whether an AI helped and how well you checked it.

That is all. Tell us on the [Cubora Discord](https://discord.gg/YEbB3juR5r) which language you take, so two people don't do the same one.

To add more later, open your `translations/hu/all.yml` on GitHub, click the pencil, and save.

## Rules

- Change only the right side. The left side is the English text and must stay exactly as it is.
- Keep `{1}`, `{2}` and so on. They become names and numbers. You may move them.
- Keep commands such as `/home`, and `&a` colour codes.
- A quote inside a text is written `\"`, and a new line `\n`.
- Only translate into a language you speak well enough to check it.

## Three smaller files instead

The same texts also come as three files. A language folder may use these, `all.yml`, or both; a line in one of these wins over the same line in `all.yml`.

| File | What it translates | Lines |
|---|---|---|
| `launcher.yml` | The desktop launcher and its widget | about 1,700 |
| `minecraft.yml` | What players and staff read in the game | about 3,000 |
| `discord.yml` | What the bot writes on Discord | about 2,600 |

```yaml
"@language": "Magyar"
"Continue": "Tovább"
"Stop {1}": "{1} leállítása"
"Start": ""
```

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

The text itself is the key, so code is written in English as usual. After changing texts run `npm run texts` in `launcher/` (launcher), then `python3 tools/list-messages.py` (plugin, bot and `en/all.yml`; `python3 tools/join-texts.py` writes `all.yml` alone). A test fails when `all.yml` is behind the three lists. The launcher translates everything that goes through `h()`; use `raw()` for names and console lines. The bot's texts are translated as they are sent (`DiscordWords`).
