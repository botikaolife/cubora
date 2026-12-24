'use strict';

/* How to get a Discord bot of your own, for the setup and the Discord page. */

/** A button as it looks on Discord's page, so that people know what to search for. */
const onTheirPage = (text, kind = 'blue') => h(`span.theirs.${kind}`, text);

function botSteps(value, oninput) {
  return h('ol.steps.make',
    h('li', h('strong', 'Make a bot. It is free and takes two minutes.'),
      h('div.row', h('button.primary', { type: 'button', id: 'open-portal', onclick: (event) => act(event, () => call('openLink', 'discordApps')) }, 'Open Discord’s page')),
      h('span.help', 'Sign in with your own Discord account. At the top right press ', onTheirPage('New Application'), ', type any name, tick the box and press ', onTheirPage('Create'), '.')),
    h('li', h('strong', 'Copy its token.'),
      h('span.help', 'On the left choose ', onTheirPage('Bot', 'menu'), '. Press ', onTheirPage('Reset Token'), ', then ', onTheirPage('Yes, do it!'), ' and ', onTheirPage('Copy'), '. Discord may ask for your password or a code.')),
    h('li', h('strong', 'Privileged intents: nothing to do, usually.'),
      h('span.help', 'The bot has to see who is on your Discord server and what is written there. The launcher switches that on by itself. If it says one is still off, open ', onTheirPage('Bot', 'menu'), ' on Discord’s page and switch on ', onTheirPage('Server Members Intent'), ' and ', onTheirPage('Message Content Intent'), ' under Privileged Gateway Intents.')),
    h('li', h('strong', 'Paste it here.'),
      h('div.row',
        h('input', { id: 'token', type: 'password', autocomplete: 'off', placeholder: 'Bot token', value, oninput: (e) => oninput(e.target.value) }),
        h('button', {
          type: 'button', id: 'paste-token',
          onclick: (event) => act(event, async () => {
            const token = await call('pasteToken');
            if (!token) return notice('warn', 'What you copied is not a bot token. Press Reset Token on Discord’s page, then Copy.');
            oninput(token);
            $('token').value = token;
            return notice('ok', 'Pasted. Go on.');
          }),
        }, 'Paste')),
      h('span.help', 'That is all: the launcher switches on what the bot needs. Never show the token to anyone. Whoever has it can do anything on your Discord server. It stays on this computer and is only sent to Discord.')));
}
