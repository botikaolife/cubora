'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, settings, paper, bot, addresses, whitelist, waiting, features, worlds, waitingWorlds } = app.state;
  const on = server.state === 'running';
  const todo = [
    !bot && ['Connect your Discord bot', 'discord'],
    settings['white-list'] === 'true' && whitelist.length < 2 && ['Allow your friends to join', 'players'],
    ['See how friends reach your server', 'join'],
  ].filter(Boolean);
  return h('section',
    h('div.hero', { className: `hero ${server.state}` },
      h('div', h('p.state', h('i.dot'), STATES[server.state]),
        h('h1', app.state.name),
        h('p', `Minecraft ${paper.version}`, on && [' · on for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt))],
          server.state === 'starting' && !features && ' · the first start takes a few minutes')),
      h('div.row', powerButtons())),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start, and a lobby where players choose between them. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    h('div.columns',
      h('div.panel', h('h2', `Players ${on ? `${server.players.length} of ${settings['max-players'] || '?'}` : ''}`),
        server.players.length ? h('ul.plain', server.players.map((player) => h('li', h('strong', player.name), h('span.help', duration(Date.now() - player.since)))))
          : h('p.help', on ? 'Nobody is on right now.' : 'The server is off.')),
      h('div.panel', h('h2', 'Join on this computer'), h('p.help', 'Minecraft, Multiplayer, Add Server:'),
        copyable(addresses.port === 25565 ? 'localhost' : `localhost:${addresses.port}`))),
    worlds && h('div.panel', h('h2', 'Worlds'), h('ul.plain', worlds.list.filter((one) => !one.removed).map((one) => h('li',
      h('button.link', { onclick: () => { app.values.world = one.id; go('worlds'); } }, one.name), on && h('span.help', one.online === 1 ? '1 player' : `${one.online} players`))))),
    h('div.panel', h('h2', 'Next steps'), h('ul.plain', todo.map(([text, page]) => h('li', h('button.link', { onclick: () => go(page) }, text))))));
}
