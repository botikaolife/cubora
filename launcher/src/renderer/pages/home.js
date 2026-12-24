'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, settings, paper, bot, whitelist, waiting, features, worlds, waitingWorlds, backups, busy } = app.state;
  const on = server.state === 'running';
  const todo = [
    !bot && ['Connect your Discord bot', 'discord'],
    settings['white-list'] === 'true' && whitelist.length < 2 && ['Allow your friends to join', 'players'],
    settings['online-mode'] === 'false' && !passwordLoginOn() && ['Switch on password login: anyone can join under any name', 'settings'],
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
    on && loadPanel(),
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
    const worlds = await call('worldLoad');
    if (app.state.open !== id) return;
    const first = !app.values.load;
    app.values.load = worlds;
    if (app.page !== 'home' || !worlds) return;
    if (first) render(); else $('load')?.replaceWith(loadPanel());
  } catch { /* the server is stopping; the next round tells */ } finally {
    app.readingStats = false;
  }
}

/** Where the server's work goes. The counts are what is there; the share is worked out from them. */
function loadPanel() {
  const worlds = app.values.load;
  if (!worlds) return null;
  return h('div.panel', { id: 'load' }, h('h2', 'What each world costs'),
    h('ul.plain.load', worlds.map((one) => {
      const bar = h('div.bar', h('i'));
      bar.firstChild.style.width = `${one.share}%`;
      return h('li', h('strong', one.name), bar, h('span', `about ${one.share}%`),
        h('span.help', `${one.players === 1 ? '1 player' : `${one.players} players`} · ${one.chunks} chunks loaded · ${one.things} creatures and items`
          + (one.busiest ? ` · most around ${one.busiest} (${one.near})` : '')));
    })),
    h('p.help', 'The percentages are an estimate from the loaded chunks, creatures and items, as Minecraft does not measure each world or player.'));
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

/** Off until wanted. */
function widgetPanel() {
  const info = app.values.widget;
  if (!info) return null;
  const change = (changes) => act(null, async () => {
    app.values.widget = await call('setWidget', changes);
    render();
    return true;
  });
  return h('div.panel', { id: 'widget' },
    h('label.line', h('span', h('strong', 'Desktop widget'), h('span.help.block', 'A small window with the server, players, lag, memory and address. It stays on your desktop, also above Wallpaper Engine, Lively and other live wallpapers. Drag it where you like.')),
      toggle({ id: 'widget-on', checked: info.on, label: 'Desktop widget', onchange: (e) => change({ on: e.target.checked }) })),
    info.on && h('label.line', h('span', 'Keep it above other windows'),
      toggle({ id: 'widget-top', checked: info.onTop, label: 'Keep the widget above other windows', onchange: (e) => change({ onTop: e.target.checked }) })));
}

async function readWidget() {
  try {
    app.values.widget = await call('widget');
    if (app.page === 'home') render();
  } catch { /* the page works without it */ }
}
