# Your first contribution

This guide is for people who have never changed someone else's project before. You need a free GitHub account. For translations and guides you need nothing else.

## Five words you will meet

| Word | Meaning |
|---|---|
| Repository | The project's folder on GitHub, with its whole history |
| Fork | Your own copy of it, where you can't break anything |
| Branch | A separate line of work inside your copy, one per change |
| Commit | A saved step, with a short note on what you did |
| Pull request | "Here is my change, please take it." The maintainer reads it, and accepting it is called merging |

## 1. Pick a task

Choose one from [FIRST_TASKS.md](FIRST_TASKS.md) or an issue with the label `good first issue`. Write in the issue that you are taking it, so that nobody does it twice. If there is no issue for it yet, open one with the task's code and name.

Do you have [an idea of your own](IDEAS.md)? Open an issue first, so that you don't work on something that won't fit.

## 2. Make your change

### In the browser (translations and guides)

1. Open the file on GitHub and click the pencil. GitHub makes a fork for you.
2. Make your change.
3. Click **Commit changes**, then **Propose changes**.

For a new file, open its folder and use **Add file**.

### On your computer (code)

You need Git, JDK 17 or newer, and Maven. IntelliJ IDEA Community brings Maven with it: open the `plugin` folder as a project.

1. Click **Fork** on GitHub.
2. Get your copy and start a branch:
   ```bash
   git clone https://github.com/YOUR-NAME/minecord.git cubora
   cd cubora
   git checkout -b my-change
   ```
3. Make your change. [CODE_MAP.md](CODE_MAP.md) says where things are.
4. Build it and run the tests:
   ```bash
   cd plugin
   mvn -B -q verify
   ```
   No error at the end means everything passed. The plugin is now in `target/cubora.jar`.
   For a change in the launcher (`launcher/`), you need Node.js 22 instead: run `npm ci`, then `npm test`, and `npm start` to see it.
5. If players can see your change, try it on a test server: put the jar into the `plugins` folder of a Paper server and start it.
6. Save it and send it to your fork:
   ```bash
   git add -A
   git commit -m "Say in a few words what changed"
   git push -u origin my-change
   ```

Never commit a bot token, a `config.yml` from a real server, or a database.

## 3. Open the pull request

GitHub shows a **Compare & pull request** button after you push. The form asks what changed and how you tested it. Leave out the parts that don't fit your change, and say plainly what you did not test. That is fine.

## 4. What happens next

The maintainer reads your change and may ask for something to be different. That is normal and not a bad sign. Commit to the same branch again and the pull request updates by itself.

## Using AI tools

You may. Say so in the pull request, read everything before you send it, and be ready to explain it. For translations, only send a language you speak well.

## Stuck?

Ask in the issue or the pull request. "I don't understand step 2" is a good question, and it helps us improve this page.
