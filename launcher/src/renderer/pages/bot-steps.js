'use strict';

/* How to get a Discord bot of your own, for the setup and the Discord page. In the order of Discord's own pages. */

/** A button as it looks on Discord's page, so that people know what to search for. */
const onTheirPage = (text, kind = 'blue') => h(`span.theirs.${kind}`, text);

/** One stop on Discord's page. Lettered, so that it never looks like a step of the setup. */
const guidePart = (title, ...children) => h('li', h('strong', title), ...children);
const guideText = (...children) => h('p.help', ...children);

/** A call that Discord may ask to wait for: counts down, then does it again by itself. */
async function patiently(action, ...args) {
  for (let tries = 0; ; tries++) {
    try {
      return await call(action, ...args);
    } catch (error) {
      const seconds = Number(/Discord is busy\. Wait (\d+) s\./.exec(error.message)?.[1]);
      if (!seconds || seconds > 600 || tries >= 3) throw error;
      const text = h('span');
      const box = h('div.notice.warn', text);
      $('notices').append(box);
      for (let left = seconds; left > 0; left--) {
        text.textContent = `Discord is busy. Trying again in ${left} s.`;
        await new Promise((resolve) => setTimeout(resolve, 1000));
      }
      box.remove();
    }
  }
}

function botSteps(value, oninput) {
  return h('ol.guide', { type: 'A' },
    guidePart('New Application',
      guideText('Sign in with your own Discord account. At the top right press ', onTheirPage('New Application'), ', type a name, tick the box and press ', onTheirPage('Create'), '. It is free.'),
      h('div.row', h('button.primary', { type: 'button', id: 'open-portal', onclick: (event) => act(event, () => call('openLink', 'discordApps')) }, 'Open Discord’s page'))),
    guidePart('The Bot page: name and pictures',
      guideText('On the left choose ', onTheirPage('Bot', 'menu'), '. Give the bot its ', h('b', 'Username'), ', an ', h('b', 'Icon'), ' and, if you like, a ', h('b', 'Banner'), '. Then press ', onTheirPage('Save Changes', 'green'), '.')),
    guidePart('The same page: the token',
      guideText('Press ', onTheirPage('Reset Token'), ' and ', onTheirPage('Yes, do it!'), '. Discord asks for your password or your two-step code. Then press ', onTheirPage('Copy'), '.'),
      guideText('The token is shown only once. Keep it somewhere safe, such as a password manager: if it is lost, you have to reset it again.'),
      h('div.secret', { role: 'note' }, h('strong', 'Never share the token.'),
        h('p', 'Whoever has it controls your bot, and with it your Discord server: they can delete channels and remove people. Do not send it to anyone, and do not show it in a screenshot, stream or video. If it got out, press Reset Token at once.'))),
    guidePart('The same page: two switches',
      guideText('Further down, under ', h('b', 'Privileged Gateway Intents'), ', switch on ', onTheirPage('Server Members Intent', 'menu'), ' and ', onTheirPage('Message Content Intent', 'menu'), ', then ', onTheirPage('Save Changes', 'green'), '. The bot has to see who is on your Discord server and what is written there.')),
    guidePart('Paste the token here',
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
      guideText('It stays on this computer and is only sent to Discord.')));
}

/** The invite link is made by the launcher; `open(smaller)` opens it in the browser. */
function inviteBox(open, { button = 'Invite the bot', main = true } = {}) {
  const smaller = Boolean(app.values.smallerRights);
  const choice = (value, id, title, text) => h('label.pick',
    h('input', { id, type: 'radio', name: 'bot-rights', checked: smaller === value, onchange: () => { app.values.smallerRights = value; render(); } }),
    h('span', h('b', title), h('span.help', ` ${text}`)));
  return h('div.invite',
    choice(false, 'rights-admin', 'Administrator (recommended)', 'Everything works, with nothing else to set.'),
    choice(true, 'rights-smaller', 'A smaller set of rights', 'For a bigger Discord server. The Administrator role for operators does not work then.'),
    h('div.row', h(main ? 'button.primary' : 'button', { type: 'button', id: 'invite-bot', onclick: (event) => act(event, () => open(smaller)) }, button)),
    h('p.help', 'Your browser opens: choose your Discord server and press Authorize.'),
    fold('invite-by-hand', 'Make the link yourself',
      h('ol.steps',
        h('li', 'On Discord’s page choose ', onTheirPage('OAuth2', 'menu'), ' on the left and find the URL Generator.'),
        h('li', 'Under Scopes tick ', onTheirPage('bot', 'menu'), ' and ', onTheirPage('applications.commands', 'menu'), '.'),
        h('li', 'Under Bot Permissions tick ', onTheirPage('Administrator', 'menu'), '.'),
        h('li', 'For Integration Type choose ', onTheirPage('Guild Install', 'menu'), '. With User Install, Discord answers "invalid scopes".'),
        h('li', 'Copy the generated address and open it in your browser.'))));
}
