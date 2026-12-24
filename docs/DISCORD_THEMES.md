# Discord themes

`/setup` on Discord asks a few questions and then builds the server. The answers decide **which** channels and roles there are. The theme decides **how they look**: emojis, names, colours and the welcome message. People choose one by how `general` looks in it. A theme cannot change permissions.

One theme is one JSON file.

## Make one

1. Copy `plugin/src/main/resources/themes/dot.json` and give the file a new name, for example `ocean.json`.
2. Change `id` to the same name, then the rest.
3. To try it on your own server without building anything, put the file in `plugins/Cubora/themes/`, restart, run `/setup` and choose **Theme**.
4. To send it to everyone, open a pull request with the file in `plugin/src/main/resources/themes/`. It is found by itself; there is no list to add it to.

`mvn -B -q test -Dtest=BlueprintTest,SetupScreensTest` (in `plugin/`) reads every theme and says what is wrong.

## What is in the file

| Setting | Needed | What it does |
|---|---|---|
| `id` | yes | 1 to 32 characters: a-z, 0-9 and `-` |
| `name`, `emoji`, `description` | yes | What people see when they choose a theme. One short sentence, up to 100 characters |
| `color` | yes | The main colour, such as `#f4a261` |
| `text` | | Pattern for text channels. The usual one is `{emoji}」{name}` |
| `voice` | | Pattern for voice rooms |
| `category` | | Pattern for the headings |
| `role` | | Pattern for roles. The usual one is `{name}` |
| `upper-categories` | | `true` writes headings in capitals |
| `emojis` | | Another emoji for a part |
| `names` | | Another name for a part, such as `"chat": "tavern"` |
| `colors` | | Role colours |
| `welcome` | | The welcome message. `{mention}`, `{name}`, `{server}` and `{count}` are filled in |

Everything you leave out keeps its usual look.

The part names are in `Blueprint.java`. With a wrong one, the message lists all that exist.

## Good to know

- Discord removes signs like `!`, `.`, `:`, `|` and `[ ]` from text channel names. Use `」`, `・`, `┃` or `︙`.
- Keep names plain enough that a new member finds the chat and the rules at once.
- Use your own words and emojis. Don't use names or logos of other games or companies.
