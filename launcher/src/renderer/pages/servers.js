'use strict';

/* Before a server is open: the list to choose from, and the ways to get another one. */

function serversPage() {
  return h('section.servers', head('Your servers', h('button.primary', { id: 'add', onclick: () => go('add') }, 'Add a server')),
    h('p.help', app.state.servers.length ? 'Choose the server you want to look after. Servers that are on keep running while you look at another one.' : 'There is no server in the list.'),
    // Those that are on come first.
    [...app.state.servers].sort((a, b) => (a.state === 'stopped') - (b.state === 'stopped')).map((one) => h('div.server-card', { className: `server-card ${stateClass(one)}` },
      h('span', h('strong', raw(one.name)),
        h('span.state', { className: `state ${stateClass(one)}` }, h('i.dot'), stateName(one), one.state === 'running' && ` · ${one.players === 1 ? '1 player' : `${one.players} players`}`),
        h('span.help', `Minecraft ${one.minecraft}`), h('span.small', raw(one.root))),
      h('div.row', h('button.primary', { id: `server-${one.id}`, onclick: (event) => openServer(one.id, event) }, 'Open'),
        h('button', { id: `remove-${one.id}`, disabled: one.state !== 'stopped' || Boolean(one.busy), title: one.state === 'stopped' ? '' : 'Stop the server first', onclick: (event) => removeServer(one, event) }, 'Remove')))),
    removedPanel(),
    h('p', h('button.link', { id: 'launcher-settings', onclick: () => go('launcher') }, 'Themes and launcher settings')));
}

/** Servers that were only taken off the list. Everything about them is still there. */
function removedPanel() {
  const { removed } = app.state;
  if (!removed.length) return null;
  return h('div.panel.lines', { id: 'removed' }, h('h2', 'Taken off the list'),
    removed.map((one) => h('div.line', h('div', h('strong', raw(one.name)), h('p.help', one.there ? raw(one.root) : 'Its folder is not on this computer any more.')),
      one.there ? h('button.small', { id: `back-${one.id}`, onclick: (event) => act(event, () => call('bringBack', one.id)) }, 'Bring back')
        : h('button.small', { onclick: (event) => act(event, () => call('dropRemoved', one.id)) }, 'Forget it'))));
}

/** Two ways to get rid of a server: off the list, or off the disk. The second one has to be typed. */
async function removeServer({ id, name }, event) {
  const button = { currentTarget: event.currentTarget };
  let found = {};
  const known = await act(button, async () => {
    try {
      found = await call('sizeOnDisk', id);
    } catch (error) {
      found = { refused: error.message }; // it can still leave the list
    }
    return true;
  });
  if (!known) return;
  const dialog = $('dialog');
  const done = async (action, text, ...args) => {
    dialog.close();
    if (!(await act(null, async () => { await call(action, id, ...args); return true; }))) return;
    app.state = await call('state');
    go(startPage());
    notice('ok', text);
  };
  const yes = h('button.danger', { id: 'delete-yes', disabled: true, onclick: () => done('deleteServer', 'The server was deleted.', $('delete-word').value) }, 'Delete for good');
  dialog.onclose = null;
  dialog.replaceChildren(
    h('h2', h('span', 'Remove '), raw(name), '?'),
    h('div.way', h('strong', 'Only remove from the list'),
      h('p', 'All files stay on this computer. You can bring it back at any time, under Your servers.'),
      h('button', { id: 'only-list', onclick: () => done('forget', 'Taken off the list. You find it under Your servers.') }, 'Only remove from the list')),
    h('div.way.danger', h('strong', 'Delete everything'),
      found.refused ? h('p.problem', found.refused) : [
        h('p', `Deletes the worlds, the settings and ${found.backups === 1 ? '1 backup' : `${found.backups} backups`} of this server for good. This frees ${size(found.bytes)}. Your other servers are not touched.`),
        h('p.path', raw(found.root)),
        h('div.type-word',
          h('label', { htmlFor: 'delete-word' }, 'To delete, type the word ', h('b', raw('delete')), ' in this box:'),
          h('input', { id: 'delete-word', type: 'text', autocomplete: 'off', spellcheck: false, placeholder: 'Type delete here', oninput: (e) => { yes.disabled = e.target.value.trim().toLowerCase() !== 'delete'; } }),
          h('span.help', 'The delete button stays grey until you have typed it.'))]),
    h('div.row.end', h('button', { id: 'delete-no', autofocus: true, onclick: () => dialog.close() }, 'Cancel'), !found.refused && yes));
  dialog.showModal();
}

function addPage() {
  const first = !app.state.servers.length;
  return h('section.welcome',
    first && h('img.logo', { src: 'logo.svg', alt: '' }),
    h('h1', first ? 'Run your own Minecraft server with friends' : 'Add a server'),
    h('div.choices.three',
      h('button.choice', { id: 'choose-own', onclick: () => startSetup() },
        h('strong', 'Make a new server'),
        h('span', 'It runs on this computer. The launcher downloads and sets up everything. Free.')),
      h('button.choice', { id: 'choose-import', onclick: () => go('bring') },
        h('strong', 'Bring in a server you have'),
        h('span', 'From a folder, another computer or a hosting provider, with its worlds and plugins.')),
      h('button.choice', { id: 'choose-friend', onclick: () => go('friend') },
        h('strong', 'Something from a friend'),
        h('span', 'Make a server like theirs from a code, or run one server together in turns.'))),
    h('p', h('button.link', { id: 'choose-host', onclick: () => go('hosting') }, 'I want to use a hosting provider'), h('span.help', ' You then only need the plugin.')),
    !first && h('div.row', h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('p.small', 'Cubora is open source. ', link('project', 'Look at the project'), ' · ', h('button.link', { id: 'launcher-themes', onclick: () => go('launcher') }, 'Themes')),
    h('p.small', 'Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'));
}
