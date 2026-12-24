'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, settings, paper, bot, whitelist, waiting, features, worlds, waitingWorlds, backups, busy } = app.state;
  const on = server.state === 'running';
  const todo = [
    !bot && ['Connect your Discord bot', 'discord'],
    settings['white-list'] === 'true' && whitelist.length < 2 && ['Allow your friends to join', 'players'],
  ].filter(Boolean);
  return h('section.home',
    h('div.hero', { className: `hero ${server.state}` },
      h('div', h('h1', app.state.name),
        h('div.badges',
          h('p.badge.state', h('i.dot'), STATES[server.state]),
          h('p.badge', `Minecraft ${paper.version}`),
          on && h('p.badge', 'On for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt)))),
        server.state === 'starting' && !features && h('p.help', 'The first start takes a few minutes.')),
      h('div.row', powerButtons())),
    sharedHint(),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start, and a lobby where players choose between them. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    statsPanel(),
    friendsPanel(),
    addressPanel(),
    h('div.columns',
      h('div.panel', h('h2', 'Who is playing'),
        server.players.length ? h('ul.plain', server.players.map(onlinePlayer))
          : h('p.help', on ? 'Nobody is on right now.' : 'The server is off.')),
      worlds && h('div.panel', h('h2', 'Worlds'), h('ul.plain', worlds.list.filter((one) => !one.removed).map((one) => h('li',
        h('button.link', { onclick: () => { app.values.world = one.id; go('worlds'); } }, one.name), on && h('span.help', one.online === 1 ? '1 player' : `${one.online} players`))))),
      backupPanel(backups, busy, server),
      h('div.panel', h('h2', 'Discord bot'),
        h('p.help', !bot ? 'Not connected.' : on ? `${bot.name} is set up and runs with the server.` : `${bot.name} is set up. It is online while the server is.`),
        h('button.link', { onclick: () => go('discord') }, bot ? 'Discord settings' : 'Connect a bot'))),
    widgetPanel(),
    todo.length > 0 && h('div.panel', h('h2', 'Next steps'), h('ul.plain', todo.map(([text, page]) => h('li', h('button.link', { onclick: () => go(page) }, text))))));
}

function backupPanel(backups, busy, server) {
  return h('div.panel', h('h2', 'Last backup'),
    h('p.help', backups.length ? `${when(backups[0].created)} · ${size(backups[0].size)}` : 'None yet.'),
    h('div.row', h('button.small', { id: 'backup-now', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: async (event) => {
      if (await act(event, async () => { await call('backup'); return true; })) notice('ok', 'Backup made.');
    } }, 'Back up now'), h('button.link', { onclick: () => go('backups') }, 'All backups')));
}

/** The addresses that work without the internet, and why every server here shows the same one. */
function addressPanel() {
  const { addresses, servers } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const row = (name, address) => h('div.line', h('span', name), copyable(address));
  return h('div.panel', { id: 'addresses' }, h('h2', 'IP address at home'),
    row('On this computer', `localhost${port}`),
    addresses.lan.map((address) => row('On the same Wi-Fi', `${address}${port}`)),
    servers.length > 1 && h('p.help', `All your servers show the same numbers, because the address belongs to this computer. They differ by the port, the number after the colon (none means 25565). This server uses port ${addresses.port}. Two servers that are on at the same time need different ports.`));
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

/** A number that matters, with how full it is. */
function tile(name, value, note, share = null, tone = '') {
  const bar = share !== null && h('div.bar', h('i'));
  if (bar) bar.firstChild.style.width = `${Math.round(Math.max(0, Math.min(1, share)) * 100)}%`;
  return h('div.tile', { className: `tile ${tone}` }, h('p.help', name), h('p.figure', value), bar, h('p.help', note));
}

function statsPanel() {
  const { server, settings, memoryMb } = app.state;
  const on = server.state === 'running';
  const { tps, memory, processor } = (on && app.values.stats) || {};
  const known = (value) => value !== null && value !== undefined;
  const [speed, tone] = !known(tps) ? [null, ''] : tps >= 19 ? ['Good', 'good'] : tps >= 15 ? ['A bit slow', 'slow'] : ['Lagging', 'bad'];
  const max = Number(settings['max-players']) || null;
  const allowed = memoryMb * 1024 * 1024;
  const waiting = on ? '…' : '–';
  return h('div.tiles', { id: 'stats' },
    tile('Players', on ? `${server.players.length} of ${max ?? '?'}` : waiting, 'on right now', on && max ? server.players.length / max : 0),
    tile('Speed', speed || waiting, speed ? `${tps.toFixed(1)} of 20 ticks a second` : '20 ticks a second is full speed', speed ? tps / 20 : 0, tone),
    tile('Memory', memory ? size(memory) : waiting, `of ${gigabytes(memoryMb)} allowed`, memory ? memory / allowed : 0, memory > allowed * 1.2 ? 'slow' : ''),
    tile('Processor', known(processor) ? `${processor}%` : waiting, `of 100% of this computer`, known(processor) ? processor / 100 : 0, processor >= 90 ? 'slow' : ''));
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
