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
  return h('section', head('Something from a friend', h('button', { id: 'back', onclick: () => go('add') }, 'Back')),
    h('div.panel', h('h2', 'A setup'),
      h('p', 'You get a server like theirs, with the same features, worlds and settings, but new and empty.'),
      h('textarea', { id: 'setup-code', placeholder: 'Paste the code, it starts with CUBORA1-', spellcheck: false, value: values.setupCode || '', oninput: (e) => { values.setupCode = e.target.value; $('use-code').disabled = !e.target.value.trim(); } }),
      h('div.row',
        h('button.primary', { id: 'use-code', disabled: !values.setupCode?.trim(), onclick: (event) => use(event, () => call('readSetup', values.setupCode)) }, 'Use this code'),
        h('button', { id: 'use-file', onclick: (event) => use(event, () => call('chooseSetup')) }, 'Open a setup file'))),
    h('div.panel', h('h2', 'A server you run in turns'),
      h('p', 'You and your friends run the same server and world, whoever is at the computer. Only one of you at a time.'),
      h('ol.steps',
        h('li', 'Your friend shares a folder with you, on Google Drive, OneDrive, Dropbox or Syncthing, and lets you edit it.'),
        h('li', 'Install the app of that service, so that the folder is on this computer. On Google Drive, first add the folder to My Drive as a shortcut.'),
        h('li', 'Choose that folder here.')),
      h('div.row', h('button', { id: 'join-folder', onclick: (event) => join(event, async () => { const folder = await call('chooseSharedFolder'); return folder && call('inspectShared', folder); }) }, 'Choose the shared folder')),
      google.offered && h('div.form',
        field('Or an invitation code for Google Drive', h('div.row',
          h('input', { id: 'invite-code', type: 'text', placeholder: 'CUBORA-DRIVE-…', value: values.inviteCode || '', oninput: (e) => { values.inviteCode = e.target.value; } }),
          h('button', { id: 'join-google', onclick: (event) => { notice('ok', 'Sign in on the page that opens in your browser, and choose all three files there.'); join(event, () => call('acceptInvite', values.inviteCode || '')); } }, 'Join with Google')),
        'It is in the email your friend’s invitation sent you.'))));
}
