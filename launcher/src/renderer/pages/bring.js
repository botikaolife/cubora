'use strict';

/* Getting a server from somewhere else: the user's own, or something a friend shares. */

const backToAdd = () => h('div.row', h('button', { id: 'back', onclick: () => go('add') }, 'Back'));

function bringPage() {
  const { receiving } = app.state;
  const bring = (action) => async (event) => {
    const found = await act(event, () => call(action));
    if (found) startSetup(found);
  };
  return h('section.welcome',
    h('h1', 'Where is your server?'),
    h('div.choices',
      h('button.choice', { id: 'bring-folder', disabled: receiving, onclick: bring('chooseServer') },
        h('strong', 'In a folder'),
        h('span', 'On this computer. The launcher makes a copy and leaves the old one alone.')),
      h('button.choice', { id: 'bring-file', disabled: receiving, onclick: bring('chooseServerFile') },
        h('strong', 'In one file'),
        h('span', 'A .zip or .tar.gz: a backup from your hosting provider, or what another launcher saved.'))),
    receiving ? h('div.row', h('span', 'Unpacking and looking at it…'), h('button', { id: 'cancel', onclick: () => call('cancel') }, 'Cancel')) : backToAdd(),
    h('div.panel', h('h2', 'From a hosting provider'), h('ol.steps',
      h('li', 'Stop the server in the panel of your provider.'),
      h('li', 'Make a backup there and download it. Without backups, open the file manager, mark everything, choose Archive or Compress, and download that file.'),
      h('li', 'Choose the file here. Worlds, plugins, players and settings come along.'))));
}

function friendPage() {
  const { google } = app.state;
  const values = app.values;
  const use = (event, work) => act(event, async () => { const setup = await work(); if (setup) startFromSetup(setup); });
  const join = (event, work) => act(event, async () => { const shared = await work(); if (shared) startJoining(shared); });
  const folder = () => h('div.form',
    h('p', 'Your friend shares a folder with you on Google Drive, OneDrive, Dropbox or Syncthing. When the app of that service has it on this computer, choose it here. On Google Drive, first add the folder to My Drive as a shortcut.'),
    h('div.row', h('button', { id: 'join-folder', onclick: (event) => join(event, async () => { const chosen = await call('chooseSharedFolder'); return chosen && call('inspectShared', chosen); }) }, 'Choose the shared folder')));
  const code = () => h('div.row',
    h('input', { id: 'invite-code', type: 'text', placeholder: 'CUBORA-DRIVE-…', value: values.inviteCode || '', oninput: (e) => { values.inviteCode = e.target.value; } }),
    h('button', { id: 'join-code', onclick: (event) => join(event, () => call('joinOnGoogle', values.inviteCode || ' ')) }, 'Join with this code'));
  return h('section', head('Something from a friend', h('button', { id: 'back', onclick: () => go('add') }, 'Back')),
    h('div.panel', h('h2', 'Run a friend’s server on this computer'),
      h('p', 'The same server and the same world, whoever is at the computer. Only one of you runs it at a time.'),
      google.offered ? [
        google.waiting ? googleWaiting() : h('div.row', h('button.primary.big', { id: 'join-google', onclick: (event) => join(event, () => call('joinOnGoogle')) }, 'Join with Google')),
        h('p.help', 'Your friend invites your email address first. Then sign in with that address and choose the server on the page of Google.'),
        fold('join-code', 'The server is not shown there', h('p.help', 'Enter the code from the invitation email:'), code()),
        fold('join-folder', 'Without Google sign-in', folder()),
      ] : folder()),
    h('div.panel', h('h2', 'Make a server like theirs'),
      h('p', 'The same features, worlds and settings, but new and empty.'),
      h('textarea', { id: 'setup-code', placeholder: 'Paste the code, it starts with CUBORA1-', spellcheck: false, value: values.setupCode || '', oninput: (e) => { values.setupCode = e.target.value; $('use-code').disabled = !e.target.value.trim(); } }),
      h('div.row',
        h('button', { id: 'use-code', disabled: !values.setupCode?.trim(), onclick: (event) => use(event, () => call('readSetup', values.setupCode)) }, 'Use this code'),
        h('button', { id: 'use-file', onclick: (event) => use(event, () => call('chooseSetup')) }, 'Open a setup file'))));
}

/** Choosing a world of one's own, for the setup and for "Add a world". `chosen` is what is chosen now, or null. */
function worldPicker(chosen, onchange) {
  const pick = (id, text, kind) => h('button', {
    type: 'button', id, disabled: app.state.receiving, onclick: (event) => act(event, async () => {
      const world = await call('chooseWorld', kind);
      if (world) onchange(world);
    }),
  }, text);
  if (app.state.receiving) return h('div.row', h('span', 'Unpacking and looking at it…'), h('button', { type: 'button', onclick: () => call('cancel') }, 'Cancel'));
  return h('div.row',
    chosen && h('span.chosen', raw(chosen.name), ' ', `(${[chosen.version && `Minecraft ${chosen.version}`, size(chosen.size)].filter(Boolean).join(', ')})`),
    pick('world-folder', 'Choose a folder', 'folder'), pick('world-zip', 'Choose a zip', 'file'),
    chosen && h('button.link', { type: 'button', id: 'world-none', onclick: () => onchange(null) }, 'Use a new world instead'));
}
