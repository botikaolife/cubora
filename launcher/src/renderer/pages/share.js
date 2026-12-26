'use strict';

/* Giving the open server to others: friends who run it too, its setup alone, or the whole thing as one file. */

// Saving in the middle of a game is short, so it stays out of the way.
JOB_NAMES.save = 'Saving for your friends';
JOB_NAMES.fetch = 'Fetching the newest world';
ASIDE.push('save');

const readShared = () => app.state.shared && call('lookAtShared').catch(() => {});

// Who has the server changes on other computers, so an open page looks again by itself.
setInterval(() => {
  if (['share', 'home'].includes(app.page) && app.state?.shared && app.state.server.state === 'stopped' && !app.state.busy && !document.hidden) readShared();
}, 30_000);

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

/** For the home page: is it our turn? */
function sharedHint() {
  const { shared, server, busy } = app.state;
  if (!shared) return null;
  const more = h('button.link', { onclick: () => go('share') }, 'Share');
  if (busy === 'share') return h('div.hint', { id: 'sending' }, h('p', h('strong', 'The world is being saved for your friends.'), ' Keep the launcher open until it is done. ', more), workLine());
  if (server.state === 'running' && shared.holding) return h('p.hint', 'When you stop the server, the world is uploaded for your friends by itself. ', more);
  if (server.state !== 'stopped' || busy) return null;
  if (shared.holding) return h('p.hint.warn', 'Your world is not saved for your friends yet. ', more);
  if (shared.problem) return h('p.hint.warn', `${shared.problem} `, more);
  if (shared.holder) return h('div.hint', h('p', `${shared.holder.name} is running this server now. You can start it after that. `, more), shared.holder.address && h('div.row', 'Join it at', copyable(shared.holder.address)));
  if (shared.conflict) return h('p.hint.warn', 'There are two versions of this world. Choose one before you start. ', more);
  return h('p.hint', shared.behind ? `${shared.world.by} played since. The newest world is fetched when you press Start.` : 'It is free. Press Start to run it here.');
}

function sharePage() {
  const { shared, name } = app.state;
  return h('section', head(`Share ${name}`),
    shared ? [turnPanel(), runnersPanel(), h('div.panel', fold('how', 'How it works', howItWorks(), h('p.help', TRUST))), sharedMore()] : startTurnsPanel(),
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

function howItWorks() {
  return h('ol.steps',
    h('li', h('strong', 'Press Start.'), ' The newest world comes to your computer by itself, whoever played last.'),
    h('li', h('strong', 'Play.'), ' Meanwhile your friends join you. They can not start it a second time.'),
    h('li', h('strong', 'Press Stop.'), ' The world is uploaded for everybody by itself. When that is done, the next one can press Start.'));
}

function startTurnsPanel() {
  const { google } = app.state;
  return h('div.panel', { id: 'start-turns' }, h('h2', 'Friends can run it when you are away'),
    h('p', 'Same server, same world, on whichever computer is on. Nobody has to send files.'),
    howItWorks(),
    google.offered ? [inviteField(), h('p.help', TRUST), fold('folder', 'Without Google sign-in', folderShare())] : [folderShare(), h('p.help', TRUST)]);
}

/** An email address is all it takes. The first time, this also signs in and sends the server. */
function inviteField() {
  const { google, shared, server, busy } = app.state;
  if (google.waiting) return googleWaiting();
  if (busy === 'share' && !shared) return workLine();
  const invite = (event) => act(event, async () => {
    const email = app.values.invite || '';
    await call('shareWith', email);
    app.values.invite = '';
    notice('ok', `${email.trim()} can run this server now. Google sent them an email that says how.`);
    render();
    await readPeople();
  });
  return [
    field(shared ? 'Invite another friend' : 'Email address of your friend’s Google account', h('div.row',
      h('input', { id: 'invite', type: 'text', placeholder: 'friend@gmail.com', value: app.values.invite || '', oninput: (e) => { app.values.invite = e.target.value; }, onkeydown: (e) => { if (e.key === 'Enter') $('send-invite').click(); } }),
      h(`button${shared ? '' : '.primary'}`, { id: 'send-invite', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: invite }, 'Invite')),
    !google.account ? 'Your browser then asks you to sign in with Google, only once. The world is kept in your Google Drive, and the launcher sees nothing else there.'
      : !shared && `Signed in as ${google.account}. The world is kept in your Google Drive.`),
    google.account && !shared && h('button.link', { id: 'sign-out', onclick: (event) => act(event, () => call('signOut')) }, 'Use another account'),
  ];
}

function folderShare() {
  const { server, busy } = app.state;
  const off = Boolean(busy) || ['starting', 'stopping'].includes(server.state);
  return h('div.form',
    busy === 'share' && workLine(),
    h('p', 'Your friends and you need one folder that Google Drive, OneDrive, Dropbox or Syncthing keeps the same on all your computers. Let your friends edit it.'),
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

/** What to do about the world here and the one the friends have. */
const saveForFriends = (event) => act(event, async () => { if (await call('shareNow')) notice('ok', 'Your friends have your newest world.'); });

async function keepMine(event) {
  const { by } = app.state.shared.world;
  const button = { currentTarget: event.currentTarget };
  if (await confirmFirst({ title: 'Keep your world?', text: `Your friends go on with your world. What ${by} built since then is no longer used.`, yes: 'Keep mine', danger: true })) saveForFriends(button);
}

async function keepTheirs(event) {
  const { by } = app.state.shared.world;
  const button = { currentTarget: event.currentTarget };
  if (await confirmFirst({ title: `Keep the world from ${by}?`, text: 'It comes to this computer now. Your own version is not deleted: it is kept in a folder beside the server.', yes: 'Keep theirs' })) act(button, () => call('useTheirs'));
}

async function takeOver(event) {
  const { holder, world } = app.state.shared;
  const button = { currentTarget: event.currentTarget };
  if (await confirmFirst({ title: `Go on without ${holder.name}?`, text: `The server starts here with the world from ${when(world.at)}. What ${holder.name} did after that is then only on their computer.`, yes: 'Start here' })) startServer(button, true);
}

/** Who has the server, said in a few words, and the one thing to do about it: { tone, title, text, action }. */
function turnNow() {
  const { shared, server, busy, google } = app.state;
  const { holder, world } = shared;
  const free = !busy;
  const stop = (label) => h('button.primary.big', { id: 'share-stop', disabled: busy === 'share', onclick: (event) => act(event, () => call('stop')) }, label);
  const save = h('button.primary.big', { id: 'share-now', disabled: !free, onclick: saveForFriends }, 'Save it now');
  if (server.state === 'running' && !shared.holding) {
    return { tone: 'warn', title: 'Two computers went on with it', text: `${holder?.name || world?.by || 'A friend'} started it too, so what is built here is not saved for your friends. Stop it here. After that you choose which world to keep.`, action: stop('Stop') };
  }
  if (server.state === 'running') return { tone: 'running', title: 'You are running it', text: 'Your friends can join you. When you stop, the world is uploaded for them by itself.', action: stop('Stop and save') };
  if (server.state !== 'stopped') return { tone: 'starting', title: server.state === 'starting' ? 'Starting here' : 'Stopping', text: server.state === 'starting' ? 'Your friends see that you have it.' : 'After that the world is saved for your friends.' };
  if (busy) return { tone: 'starting', title: busy === 'share' ? 'Saving the world for your friends' : busy === 'start' ? 'Getting ready to start here' : 'One moment', text: workLine() };
  if (shared.kind === 'google' && !google.account) {
    return { tone: 'warn', title: 'Sign in again', text: google.waiting ? googleWaiting() : 'Google no longer knows this launcher. Nothing is lost.', action: !google.waiting && h('button.primary.big', {
      id: 'sign-in', onclick: (event) => act(event, async () => { await call('signIn'); await call('lookAtShared'); readPeople(); }),
    }, 'Sign in with Google') };
  }
  if (shared.holding) return { tone: 'warn', title: 'Not saved for your friends yet', text: [shared.problem && h('p', shared.problem), h('p', 'They can not go on until it is. The launcher tries again by itself while it is open.')], action: save };
  if (shared.problem) return { tone: 'warn', title: 'The shared world can not be reached', text: shared.problem, action: h('button.primary.big', { id: 'look-again', onclick: (event) => act(event, () => call('lookAtShared')) }, 'Try again') };
  if (holder) {
    return { tone: 'busy', title: `${holder.name} is running it`, text: holder.stale ? `But there has been no sign of ${holder.name} for a while. The computer may have been switched off in the middle of the game.` : [h('p', `Since ${when(holder.since)}. When ${holder.name} stops, you can start it.`), holder.address && h('div.row', 'Join it at', copyable(holder.address))],
      action: holder.stale && h('button.big', { id: 'take-over', onclick: takeOver }, 'Start here anyway') };
  }
  if (shared.conflict) return { tone: 'warn', title: 'There are two versions of the world', text: `You and ${world.by} both played without seeing each other’s world. Choose the one that all of you go on with.` };
  if (!shared.known) return { tone: '', title: 'Looking who has it…' };
  return { tone: 'free', title: 'It is free', text: shared.behind ? `${world.by} played last. That world is fetched when you start.` : 'You have the newest world.', action: h('button.primary.big', { id: 'share-start', onclick: (event) => startServer(event) }, 'Start here') };
}

function turnPanel() {
  const { shared, server, busy } = app.state;
  const { world, saving } = shared;
  const { tone, title, text, action } = turnNow();
  const choose = shared.conflict && !shared.holder && !busy && !shared.problem && server.state === 'stopped';
  return h('div.hero.turn', { id: 'turn', className: `hero turn ${tone}` },
    h('div.stack', h('h1', title), typeof text === 'string' ? h('p', text) : text),
    action && h('div.row', action),
    choose && h('div.choices',
      h('button.choice', { id: 'keep-mine', onclick: keepMine }, h('strong', 'Keep mine'), h('span', 'The world on this computer. Your friends get it.')),
      h('button.choice', { id: 'keep-theirs', onclick: keepTheirs }, h('strong', `Keep the one from ${world.by}`), h('span', `Saved ${when(world.at)}. Yours stays in a folder beside the server.`))),
    world && h('p.help.saved', { id: 'last-saved' }, saving ? (saving.total ? `Saving for your friends: ${Math.round((saving.done / saving.total) * 100)}%` : 'Saving for your friends…') : `Last saved ${duration(Date.now() - world.at)} ago by ${world.by}, ${size(world.size)}.`),
    shared.problem && server.state === 'running' && shared.holding && h('p.help.bad.saved', shared.problem));
}

const LAUNCHER_PAGE = 'https://github.com/botikaolife/cubora/releases';

/** What a friend has to do, to read here and to send them. */
function friendSteps() {
  const { shared, name } = app.state;
  const google = shared.kind === 'google';
  const steps = [
    `Install the Cubora Launcher: ${LAUNCHER_PAGE}`,
    google ? 'Open it and choose Something from a friend, then Join with Google.' : 'Open the shared folder on your computer, with the app of Google Drive, OneDrive, Dropbox or Syncthing. Then open the launcher and choose Something from a friend, and that folder.',
    google && `Sign in with the email address that was invited, and choose ${name}.`,
    'Press Start. The world comes to your computer by itself, and goes back when you stop.',
  ].filter(Boolean);
  const text = [`You can run our Minecraft server "${name}" on your computer:`, ...steps.map((one, i) => `${i + 1}. ${one}`), ...(google ? [`If ${name} is not shown there, use this code: ${shared.code}`] : [])].join('\n');
  return h('div.steps-box', { id: 'friend-steps' }, h('h3', 'What your friend does now'),
    google && h('p.help', 'Google sent them an email with these steps. It can land in the spam folder, so you can also send them yourself.'),
    h('ol.steps', steps.map((one) => h('li', one))),
    h('div.row', h('button', { id: 'copy-steps', onclick: (event) => act(event, async () => { await call('copy', text); notice('ok', 'Copied. Send it to your friend, for example on Discord.'); }) }, 'Copy these steps')));
}

/** On Google Drive, the launcher itself lets people in and out. */
function runnersPanel() {
  const { shared, google } = app.state;
  if (shared.folder) return h('div.panel', h('h2', 'Friends'), h('p', 'Everyone who can edit this folder can run the server:'), h('p.path', raw(shared.folder)), h('p.help', 'The app that syncs the folder uploads the world after the launcher has put it there. Your friends can start when it has finished on both computers.'), friendSteps());
  if (!shared.owner || !google.account) return null;
  const friends = (app.values.sharedPeople || []).filter((one) => !one.owner);
  return h('div.panel.form', h('h2', 'Friends who can run it'),
    friends.length > 0 && h('ul.people', friends.map((one) => h('li', h('span', raw(one.email)),
      h('button.small', { onclick: (event) => act(event, async () => { await call('uninvite', one.id); await readPeople(); }) }, 'Remove')))),
    friends.length > 0 && friendSteps(),
    inviteField(),
    fold('code', 'A friend does not see the server', h('p.help', 'They have to sign in with the address you invited. If it is still missing, they can enter this code:'), copyable(shared.code)));
}

function sharedMore() {
  const { shared, server, busy, name } = app.state;
  const canSave = !busy && !shared.saving && !shared.holder && !shared.conflict && ((server.state === 'running' && shared.holding) || (server.state === 'stopped' && shared.changed));
  return h('div.panel', fold('more', 'More',
    h('div.line', h('div', h('strong', 'Also save while you play'), h('p.help', 'Every half hour, when somebody is on. If your computer breaks down, your friends lose little.')),
      toggle({ id: 'auto-save', checked: shared.autoSave, label: 'Also save while you play', onchange: (e) => act(null, () => call('setAutoSave', e.target.checked)) })),
    canSave && h('div.line', h('div', h('strong', 'Save it for your friends now'), h('p.help', server.state === 'running' ? 'You go on playing.' : 'You changed something here that they do not have.')),
      h('button', { id: 'share-early', onclick: saveForFriends }, 'Save now')),
    h('div.line', h('div', h('strong', 'The world from before'), h('p.help', 'When a friend’s world comes to this computer, the one it replaces is kept here until the next time.')),
      h('button', { id: 'open-last-turn', onclick: (event) => act(event, () => call('openFolder', 'backups')) }, 'Open the backup folder')),
    h('div.line', h('div', h('strong', 'Stop sharing on this computer'), h('p.help', 'The server stays here. Your friends can go on without you.')),
      h('button', {
        id: 'leave', disabled: Boolean(busy) || server.state !== 'stopped', title: server.state === 'stopped' ? '' : 'Stop the server first', onclick: async (event) => {
          const button = { currentTarget: event.currentTarget };
          const text = shared.holding ? 'Your last world is not saved for your friends yet. They go on with the one before, and yours stays only here.' : `${name} stays on this computer as it is, but no longer follows the others. Your friends can go on without you.`;
          if (await confirmFirst({ title: 'Stop sharing here?', text, yes: 'Stop sharing', danger: shared.holding })) act(button, () => call('leaveShared'));
        },
      }, 'Stop sharing'))));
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
