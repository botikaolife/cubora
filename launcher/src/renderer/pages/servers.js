'use strict';

/* Before a server is open: the list to choose from, and the ways to get another one. */

function serversPage() {
  return h('section.servers', head('Your servers', h('button.primary', { id: 'add', onclick: () => go('add') }, 'Add a server')),
    app.state.servers.map((one) => h('button.choice.server', { id: `server-${one.id}`, onclick: (event) => openServer(one.id, event) },
      h('span', h('strong', raw(one.name)), h('span', `Minecraft ${one.minecraft}`), h('span.small', raw(one.root))),
      h('span', { className: `state ${one.state}` }, h('i.dot'), STATES[one.state],
        one.state === 'running' && ` · ${one.players === 1 ? '1 player' : `${one.players} players`}`))),
    h('p.small', 'Servers that are on keep running while you look at another one.'),
    h('p', h('button.link', { id: 'launcher-settings', onclick: () => go('launcher') }, 'Themes and launcher settings')));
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
