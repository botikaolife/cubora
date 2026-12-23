# Languages and your own wording

`/settings set language.enabled on` shows Minecord's Minecraft texts in the language each player chose in their game. German, Spanish and French ship with the plugin and cover the texts that players see most; everything else stays English. They were written without a native speaker checking them, so corrections are welcome. Discord replies and the console are English.

| Setting | What it does |
|---|---|
| `language.follow-client` | Off = everyone gets `language.default` |
| `language.default` | For players whose language is missing |
| `language.prefix` | What stands before messages, with `&` colours |

## Change a text

1. Find it: `/messages find teleport`.
2. Put it in `plugins/Minecord/lang/en.yml` (or `de.yml` and so on), the original on the left:
   ```yaml
   "You claimed this chunk ({1}). /trust <player> lets friends build.": "&aYours now! &7Friends can build after /trust."
   ```
3. `/messages reload`. Mistakes are named in the console and only that line is skipped.

`{1}`, `{2}` stand for the parts that change, such as names and amounts. You may move them or leave them out. What players write is never translated or coloured by this.

## Add a language

Create `plugins/Minecord/lang/<code>.yml`, for example `nl.yml` or `pt_br.yml`. To share it, add it to `plugin/src/main/resources/lang/` and to `LanguageFiles.BUNDLED`.

After changing texts in the source, run `python3 tools/list-messages.py`. A test fails when a translation belongs to a text that no longer exists. A line in your own file that no longer matches after an update is simply not used.
