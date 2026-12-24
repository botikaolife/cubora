'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, settings, paper, bot, addresses, whitelist, waiting, features, worlds, waitingWorlds, backups, busy } = app.state;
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
    sharedHint(),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start, and a lobby where players choose between them. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    on && statsPanel(),
    on && quickPanel(),
    h('div.columns',
      h('div.panel', h('h2', `Players ${on ? `${server.players.length} of ${settings['max-players'] || '?'}` : ''}`),
        server.players.length ? h('ul.plain', server.players.map(onlinePlayer))
          : h('p.help', on ? 'Nobody is on right now.' : 'The server is off.')),
      h('div.panel', h('h2', 'Join on this computer'), h('p.help', 'Minecraft, Multiplayer, Add Server:'),
        copyable(addresses.port === 25565 ? 'localhost' : `localhost:${addresses.port}`))),
    h('div.columns',
      h('div.panel', h('h2', 'Last backup'),
        h('p.help', backups.length ? `${when(backups[0].created)} · ${size(backups[0].size)}` : 'None yet.'),
        h('div.row', h('button.small', { id: 'backup-now', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: async (event) => {
          if (await act(event, async () => { await call('backup'); return true; })) notice('ok', 'Backup made.');
        } }, 'Back up now'), h('button.link', { onclick: () => go('backups') }, 'All backups'))),
      h('div.panel', h('h2', 'Discord bot'),
        h('p.help', !bot ? 'Not connected.' : on ? `${bot.name} is set up and runs with the server.` : `${bot.name} is set up. It is online while the server is.`),
        h('button.link', { onclick: () => go('discord') }, bot ? 'Discord settings' : 'Connect a bot'))),
    worlds && h('div.panel', h('h2', 'Worlds'), h('ul.plain', worlds.list.filter((one) => !one.removed).map((one) => h('li',
      h('button.link', { onclick: () => { app.values.world = one.id; go('worlds'); } }, one.name), on && h('span.help', one.online === 1 ? '1 player' : `${one.online} players`))))),
    widgetPanel(),
    h('div.panel', h('h2', 'Next steps'), h('ul.plain', todo.map(([text, page]) => h('li', h('button.link', { onclick: () => go(page) }, text))))));
}

function onlinePlayer(player) {
  const operator = app.state.operators.some((one) => one.toLowerCase() === player.name.toLowerCase());
  return h('li', h('span', h('strong', player.name), h('span.help', ` ${duration(Date.now() - player.since)}`)),
    operator ? h('span.help', 'operator') : h('button.small', {
      id: `op-${player.name}`,
      onclick: async (event) => {
        const button = { currentTarget: event.currentTarget };
        if (await confirmFirst({ title: `Make ${player.name} an operator?`, text: 'Operators can use every command, also those that stop the server.', yes: 'Make operator' })) act(button, () => call('player', 'op', player.name));
      },
    }, 'Make operator'));
}

/** What is wanted most while playing, without going to another page. Counts for the main world. */
function quickPanel() {
  const press = (action, text) => h('button.small', { id: `quick-${action}`, onclick: (event) => act(event, () => call('world', action)) }, text);
  return h('div.panel', h('h2', 'Quick buttons'),
    h('div.row', press('morning', 'Morning'), press('night', 'Night'), press('clear', 'Clear weather'),
      h('button.link', { onclick: () => go('worlds') }, 'Always day, keep items and more rules')));
}

/** How the running server is doing, asked every few seconds while this page shows. */
async function readStats() {
  const id = app.state.open;
  if (app.state.server?.state !== 'running' || app.readingStats) return;
  app.readingStats = true;
  try {
    const stats = await call('stats');
    if (app.state.open !== id) return;
    app.values.stats = stats;
    if (app.page === 'home') $('stats')?.replaceWith(statsPanel());
  } catch { /* the server is stopping; the next round tells */ } finally {
    app.readingStats = false;
  }
}

function statsPanel() {
  const { tps, memory, processor } = app.values.stats || {};
  const speed = tps === null || tps === undefined ? null : tps >= 19 ? 'smooth' : tps >= 15 ? 'a bit slow' : 'lagging';
  const stat = (name, value, help) => h('div', h('p.help', name), h('p.figure', value), help && h('p.help', help));
  return h('div.panel.stats', { id: 'stats' },
    stat('Speed', speed ? `${tps.toFixed(1)} TPS` : '…', speed ? `${speed}, 20 is full speed` : null),
    stat('Memory', memory ? size(memory) : '…', `the game may use ${gigabytes(app.state.memoryMb)}`),
    stat('Processor', processor === null || processor === undefined ? '…' : `${processor}%`, 'of this computer'));
}

/** Off until wanted. The wallpaper buttons only show when Wallpaper Engine or Lively is on this computer. */
function widgetPanel() {
  const info = app.values.widget;
  if (!info) return null;
  const change = (event, ...args) => act(event, async () => {
    app.values.widget = await call(...args);
    render();
    return true;
  });
  return h('div.panel', { id: 'widget' },
    h('label.line', h('span', h('strong', 'Desktop widget'), h('span.help.block', 'A small window with the server, players, memory and address. Drag it where you like.')),
      toggle({ id: 'widget-on', checked: info.on, label: 'Desktop widget', onchange: (e) => change(null, 'setWidget', { on: e.target.checked }) })),
    info.on && h('label.line', h('span', 'Keep it above other windows'),
      toggle({ id: 'widget-top', checked: info.onTop, label: 'Keep the widget above other windows', onchange: (e) => change(null, 'setWidget', { onTop: e.target.checked }) })),
    info.programs.map((program) => h('div.line', h('span', program.name, h('span.help.block', program.added
      ? `Choose “Cubora widget” in ${program.name}. If it is not in the list, close ${program.name} completely and open it again.`
      : `A wallpaper with the widget on it. It takes the place of your wallpaper while you choose it.`)),
    h('button.small', { id: `wallpaper-${program.id}`, onclick: async (event) => {
      if (await change(event, program.added ? 'removeWallpaper' : 'addWallpaper', program.id) && !program.added) notice('ok', `Added to ${program.name}.`);
    } }, program.added ? 'Remove wallpaper' : 'Add wallpaper'))));
}

async function readWidget() {
  try {
    app.values.widget = await call('widget');
    if (app.page === 'home') render();
  } catch { /* the page works without it */ }
}
