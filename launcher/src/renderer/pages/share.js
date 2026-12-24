'use strict';

/* Giving the open server to others: friends who run it too, its setup alone, or the whole thing as one file. */

const readShared = () => app.state.shared && call('lookAtShared').catch(() => {});

async function readSyncedFolders() {
  if (app.state.shared || app.values.synced) return;
  app.values.synced = await call('syncedFolders').catch(() => []);
  if (app.page === 'share') render();
}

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
  const more = h('button.link', { onclick: () => go('share') }, 'Share');
  if (shared.problem) return h('p.hint.warn', `${shared.problem} `, more);
  if (shared.holding) return h('p.hint.warn', 'Your world was not given back yet, so your friends can not go on. ', more);
  if (shared.holder) return h('div.hint', h('p', `${shared.holder.name} is running this server now. You can start it after that. `, more), shared.holder.address && h('div.row', 'Join it at', copyable(shared.holder.address)));
  return h('p.hint', shared.behind ? `${shared.world.by} played since. The newest world is fetched when you press Start.` : 'It is free. Press Start to run it here.');
}

function sharePage() {
  const { shared, name } = app.state;
  return h('section', head(`Share ${name}`), shared ? turnsPanel() : startTurnsPanel(),
    h('h2', 'Something else'), setupPanel(), movePanel());
}

/** A part of the page that most people don't need. Stays open or closed when the page is drawn again. */
function fold(id, title, ...children) {
  const key = `fold-${id}`;
  return h('details.fold', { id: key, open: Boolean(app.values[key]), ontoggle: (event) => { app.values[key] = event.currentTarget.open; } }, h('summary', title), children);
}

/** While the browser asks for the Google account. */
function googleWaiting() {
  return h('div.hint', h('div.row', h('span', 'Go on in your browser, on the page of Google.'), h('button.small', { id: 'cancel-google', onclick: () => call('cancelSignIn') }, 'Cancel')));
}

function setupPanel() {
  const { features } = app.state;
  return h('div.panel', fold('setup', 'Give someone the same setup, new and empty',
    h('p', 'For someone who wants a server like yours: the same features, worlds and settings, new and empty. Your bot token, players and buildings are not in it.'),
    !features && h('p.help', 'Start the server once first, so that it can say how it is set up.'),
    h('div.row',
      h('button.primary', { id: 'copy-setup', disabled: !features, onclick: (event) => act(event, async () => { await call('copySetup'); notice('ok', 'The code is copied. Send it to your friend, for example on Discord.'); }) }, 'Copy as a code'),
      h('button', { id: 'save-setup', disabled: !features, onclick: (event) => act(event, async () => { const file = await call('saveSetup'); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save as a file')),
    h('p.help', 'In their launcher: Add a server, Something from a friend.')));
}

const TRUST = 'Only with people you trust: whoever runs the server has all of its files. Your Discord bot stays yours, and is online while you run the server.';

function startTurnsPanel() {
  const { google } = app.state;
  return h('div.panel', h('h2', 'Let a friend run it too'),
    h('p', 'When you are away, your friend presses Start on their own computer and goes on in the same world. The newest world travels by itself, and only one computer runs it at a time.'),
    google.offered ? [inviteField(), h('p.help', TRUST), fold('folder', 'Without Google sign-in', folderShare())] : [h('p.help', TRUST), folderShare()]);
}

/** An email address is all it takes. The first time, this also signs in and sends the server. */
function inviteField() {
  const { google, shared, server, busy } = app.state;
  if (google.waiting) return googleWaiting();
  const invite = (event) => act(event, async () => {
    const email = app.values.invite || '';
    await call('shareWith', email);
    app.values.invite = '';
    notice('ok', `${email.trim()} can run this server now. Google sent them an email that says how.`);
    render();
    await readPeople();
  });
  return [
    field('Email address of your friend’s Google account', h('div.row',
      h('input', { id: 'invite', type: 'text', placeholder: 'friend@gmail.com', value: app.values.invite || '', oninput: (e) => { app.values.invite = e.target.value; }, onkeydown: (e) => { if (e.key === 'Enter') $('send-invite').click(); } }),
      h('button.primary', { id: 'send-invite', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: invite }, 'Invite')),
    !google.account ? 'Your browser then asks you to sign in with Google. The world is kept in your Google Drive, and the launcher sees nothing else there.'
      : !shared && `Signed in as ${google.account}. The world is kept in your Google Drive.`),
    google.account && !shared && h('button.link', { id: 'sign-out', onclick: (event) => act(event, () => call('signOut')) }, 'Use another account'),
  ];
}

function folderShare() {
  const { server, busy } = app.state;
  const off = Boolean(busy) || ['starting', 'stopping'].includes(server.state);
  return h('div.form',
    h('p', 'Use a folder that Google Drive, OneDrive, Dropbox or Syncthing keeps the same on both computers. Share it with your friend there, and let them edit it.'),
    field('Your name', h('input', { id: 'me', type: 'text', maxLength: 30, value: app.values.me || '', oninput: (e) => { app.values.me = e.target.value; } }), 'Your friends see it when you run the server.'),
    h('div.row', (app.values.synced || []).map((one) => h('button.primary', {
      id: `share-in-${one.app.replace(' ', '-').toLowerCase()}`, disabled: off, title: one.folder,
      onclick: (event) => act(event, async () => {
        await call('shareInSynced', one.app, app.values.me || '');
        notice('ok', `The server is in your ${one.app}, in a folder whose name starts with Cubora. Share that folder with your friend and let them edit it.`);
      }),
    }, `Put it in my ${one.app}`)),
    h('button', {
      id: 'share-folder', disabled: off,
      onclick: (event) => act(event, async () => {
        const folder = await call('chooseSharedFolder');
        if (!folder) return;
        await call('share', folder, app.values.me || '');
        notice('ok', 'Shared. Your friend chooses the same folder under Something from a friend.');
      }),
    }, app.values.synced?.length ? 'Choose another folder' : 'Choose the shared folder')));
}

function turnsPanel() {
  const { shared, server, busy, name, google } = app.state;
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
  return h('div.panel', h('h2', 'You and your friends run it'), status,
    shared.kind === 'google' && !google.account && (google.waiting ? googleWaiting() : h('div.row', h('button.primary', {
      id: 'sign-in', onclick: (event) => act(event, async () => { await call('signIn'); await call('lookAtShared'); readPeople(); }),
    }, 'Sign in with Google'))),
    holder?.address && h('div.row', 'Join it at', copyable(holder.address)),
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
      (on || shared.holding || shared.changed) && h(`button${on ? '' : '.primary'}`, { id: 'share-now', disabled: !idle || Boolean(holder), onclick: share }, 'Share it now'),
      h('button', { id: 'look', onclick: (event) => act(event, () => call('lookAtShared')) }, 'Look again'),
      shared.folder && h('span.help', shared.folder)),
    shared.owner && google.account && invitePanel(),
    h('div.row', h('button.link', {
      id: 'leave', onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ title: 'Stop sharing here?', text: `${name} stays on this computer as it is, but no longer follows the others. Your friends can go on without you.`, yes: 'Stop sharing' })) act(button, () => call('leaveShared'));
      },
    }, 'Stop sharing on this computer')));
}

/** On Google Drive, the launcher itself lets people in and out. */
function invitePanel() {
  const friends = (app.values.sharedPeople || []).filter((one) => !one.owner);
  return h('div.form', inviteField(),
    friends.length > 0 && h('ul.people', friends.map((one) => h('li', h('span', one.email),
      h('button.small', { onclick: (event) => act(event, async () => { await call('uninvite', one.id); await readPeople(); }) }, 'Remove')))),
    fold('code', 'A friend does not see the server', h('p.help', 'They have to sign in with the address you invited. If it is still missing, they can enter this code:'), copyable(app.state.shared.code)));
}

function movePanel() {
  const { server, busy, paper } = app.state;
  const off = server.state !== 'stopped' || Boolean(busy);
  return h('div.panel', fold('move', 'Move this server to another computer or a hosting provider',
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
    h('p.help', 'And back again: ', h('button.link', { onclick: () => go('bring') }, 'bring it in from the provider'), '.')));
}
