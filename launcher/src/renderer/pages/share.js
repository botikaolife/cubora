'use strict';

/* Giving a server to others: its setup, turns with friends, or the whole thing as one file. */

const readShared = () => app.state.shared && call('lookAtShared').catch(() => {});

/** Who may use a server on Google Drive. Only the one who shared it can ask. */
async function readPeople() {
  if (!app.state.shared?.owner) return;
  const id = app.state.open;
  const people = await call('sharedPeople').catch(() => null);
  if (app.state.open !== id || !people) return;
  app.values.sharedPeople = people;
  if (app.page === 'share') render();
}

/** One line for the home page: is it our turn? */
function sharedHint() {
  const { shared, server, busy } = app.state;
  if (!shared || server.state !== 'stopped' || busy) return null;
  const more = h('button.link', { onclick: () => go('share') }, 'Share and move');
  if (shared.problem) return h('p.hint.warn', `${shared.problem} `, more);
  if (shared.holding) return h('p.hint.warn', 'Your world was not given back yet, so your friends can not go on. ', more);
  if (shared.holder) return h('p.hint', `${shared.holder.name} is running this server now. You can start it after that. `, more);
  return h('p.hint', shared.behind ? `${shared.world.by} played since. The newest world is fetched when you press Start.` : 'It is free. Press Start to run it here.');
}

function sharePage() {
  return h('section', head('Share and move'), setupPanel(), app.state.shared ? turnsPanel() : startTurnsPanel(), movePanel());
}

function setupPanel() {
  const { features } = app.state;
  return h('div.panel', h('h2', 'Share the setup'),
    h('p', 'For someone who wants a server like yours: the same features, worlds and settings, new and empty. Your bot token, players and buildings are not in it.'),
    !features && h('p.help', 'Start the server once first, so that it can say how it is set up.'),
    h('div.row',
      h('button.primary', { id: 'copy-setup', disabled: !features, onclick: (event) => act(event, async () => { await call('copySetup'); notice('ok', 'The code is copied. Send it to your friend, for example on Discord.'); }) }, 'Copy as a code'),
      h('button', { id: 'save-setup', disabled: !features, onclick: (event) => act(event, async () => { const file = await call('saveSetup'); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save as a file')),
    h('p.help', 'In their launcher: Add a server, Something from a friend.'));
}

function startTurnsPanel() {
  const { server, busy, google } = app.state;
  const off = server.state !== 'stopped' || Boolean(busy);
  const name = () => app.values.me || '';
  const done = () => notice('ok', 'Shared. Your friends can join it now.');
  return h('div.panel', h('h2', 'Run it in turns with friends'),
    h('p', 'When you are not at your computer, a friend can go on with the same server and world. It always runs on one computer at a time. After every stop the world goes to a place you share.'),
    h('p.hint.warn', 'Only with people you trust. Whoever runs the server has all of its files: worlds, players and plugins. Your bot token stays with you, so the bot is only online while you run it.'),
    field('Your name', h('input', { id: 'me', type: 'text', maxLength: 30, value: name(), oninput: (e) => { app.values.me = e.target.value; } }), 'Your friends see it when you run the server.'),
    h('ol.steps',
      h('li', 'Make an empty folder in Google Drive, OneDrive, Dropbox or Syncthing on this computer. Their app has to be installed.'),
      h('li', 'Share that folder with your friends there, and let them edit it. You choose who gets in.'),
      h('li', 'Choose it here:', h('div.row', h('button', {
        id: 'share-folder', disabled: off,
        onclick: (event) => act(event, async () => {
          const folder = await call('chooseSharedFolder');
          if (!folder) return;
          await call('share', folder, name());
          done();
        }),
      }, 'Choose the shared folder'), server.state !== 'stopped' && h('span.help', 'Stop the server first.')))),
    google.offered && h('div.row', h('button', {
      id: 'share-google', disabled: off,
      onclick: (event) => act(event, async () => {
        if (!google.account) {
          notice('ok', 'Sign in on the page that opens in your browser.');
          await call('signIn');
        }
        await call('shareOnDrive', name());
        done();
        readPeople();
      }),
    }, google.account ? 'Or share on Google Drive' : 'Or sign in with Google'), h('span.help', google.account ? `As ${google.account}. No other app is needed.` : 'Then no other app is needed.'),
    google.account && h('button.link', { id: 'sign-out', onclick: (event) => act(event, () => call('signOut')) }, 'Sign out')));
}

function turnsPanel() {
  const { shared, server, busy, name } = app.state;
  const { holder, world } = shared;
  const on = server.state === 'running';
  const idle = !busy && ['running', 'stopped'].includes(server.state);
  const status = shared.problem ? h('p.hint.warn', shared.problem)
    : server.state !== 'stopped' ? h('p.good', 'You are running it. Your world goes back when you stop the server.')
      : shared.holding ? h('p.hint.warn', 'Your world was not given back yet, so your friends can not go on.')
        : holder ? h('p', `${holder.name} is running it since ${when(holder.since)}.`)
          : shared.known ? h('p.good', 'It is free. Press Start on the Home page to run it here.') : h('p.help', 'Looking…');
  const share = async (event) => {
    const button = { currentTarget: event.currentTarget };
    if (shared.behind && !on && !(await confirmFirst({ title: 'Use your world instead?', text: `${world.by} played after you. If you share yours now, your friends go on with your world, and what ${world.by} did is no longer used.`, yes: 'Use mine', danger: true }))) return;
    if (await act(button, () => call('shareNow'))) notice('ok', 'Your friends have your newest world.');
  };
  return h('div.panel', h('h2', 'Run in turns with friends'), status,
    holder?.stale && server.state === 'stopped' && h('div.hint.warn', h('p', `There has been no sign of ${holder.name} for a while. Their computer may have been switched off without stopping the server.`),
      h('div.row', h('button', {
        id: 'take-over', disabled: !idle,
        onclick: async (event) => {
          const button = { currentTarget: event.currentTarget };
          if (await confirmFirst({ title: `Go on without ${holder.name}?`, text: `The server starts here with the world from ${when(world.at)}. What ${holder.name} did after that is then only on their computer.`, yes: 'Start here' })) startServer({ currentTarget: button.currentTarget }, true);
        },
      }, 'Start here anyway'))),
    world && h('p.help', `Newest shared world: ${when(world.at)}, from ${world.by}, ${size(world.size)}.`),
    shared.changed && !on && !shared.holding && h('p.help', 'You have changes on this computer that your friends do not have.'),
    h('div.row',
      (on || shared.holding || shared.changed) && h('button.primary', { id: 'share-now', disabled: !idle || Boolean(holder), onclick: share }, 'Share it now'),
      h('button', { id: 'look', onclick: (event) => act(event, () => call('lookAtShared')) }, 'Look again'),
      shared.folder && h('span.help', shared.folder)),
    shared.code && invitePanel(),
    h('div.row', h('button.link', {
      id: 'leave', onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ title: 'Stop sharing here?', text: `${name} stays on this computer as it is, but no longer follows the others. Your friends can go on without you.`, yes: 'Stop sharing' })) act(button, () => call('leaveShared'));
      },
    }, 'Stop sharing on this computer')));
}

/** On Google Drive, the launcher itself lets people in. */
function invitePanel() {
  const { shared } = app.state;
  if (!shared.owner) return null;
  const people = app.values.sharedPeople || [];
  return h('div.form',
    field('Invite a friend by their Google email address', h('div.row',
      h('input', { id: 'invite', type: 'text', value: app.values.invite || '', oninput: (e) => { app.values.invite = e.target.value; } }),
      h('button', { id: 'send-invite', onclick: (event) => act(event, async () => { await call('invite', app.values.invite || ''); app.values.invite = ''; notice('ok', 'Invited. Google sends them an email with the code.'); await readPeople(); render(); }) }, 'Invite')),
    'They can read and change the shared world until you remove them.'),
    h('p.help', 'The code, if they did not get the email:'), copyable(shared.code),
    people.length > 1 && h('ul.people', people.map((one) => h('li', h('span', one.email), one.owner ? h('span.tag', 'you')
      : h('button.small', { onclick: (event) => act(event, async () => { await call('uninvite', one.id); await readPeople(); }) }, 'Remove')))));
}

function movePanel() {
  const { server, busy, paper } = app.state;
  const off = server.state !== 'stopped' || Boolean(busy);
  return h('div.panel', h('h2', 'Move the whole server'),
    h('p', 'One file with the worlds, plugins, players and settings, for another computer or a hosting provider. The server here stays as it is.'),
    h('div.row', h('button.primary', { id: 'save-server', disabled: off, title: server.state === 'stopped' ? '' : 'Stop the server first', onclick: (event) => act(event, async () => { const file = await call('saveMoveFile'); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save as one file'),
      off && server.state !== 'stopped' && h('span.help', 'Stop the server first.')),
    h('p.help', 'Give this file only to people you trust. The bot token is not in it.'),
    h('div.columns',
      h('div', h('strong', 'To another computer'), h('ol.steps',
        h('li', 'Take the file there and install the Cubora Launcher.'),
        h('li', 'Choose Add a server, Bring in a server you have, In one file.'),
        h('li', 'Connect the Discord bot again.'))),
      h('div', h('strong', 'To a hosting provider'), h('ol.steps',
        h('li', `In their panel choose Paper ${paper.version}, start it once and stop it.`),
        h('li', 'In the file manager delete the world folders, upload the file into the main folder and choose Extract or Unarchive.'),
        h('li', 'If they gave you a port of your own, enter it again as ', h('code', 'server-port'), ' in ', h('code', 'server.properties'), '.'),
        h('li', 'For the bot, put its token into ', h('code', 'plugins/Cubora/config.yml'), '. Then start.')))),
    h('p.help', 'And back again: ', h('button.link', { onclick: () => go('bring') }, 'bring it in from the provider'), '.'));
}
