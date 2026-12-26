'use strict';

/* The first page of a server: is it on, who plays, what next. */

function homePage() {
  const { server, paper, bot, worlds, waitingWorlds, waiting, features, backups, busy } = app.state;
  const on = server.state === 'running';
  const todo = homeTodo();
  return h('section.home',
    h('div.hero', { className: `hero ${stateClass(server)}` },
      h('div', h('h1', app.state.name),
        h('div.badges',
          h('p.badge.state', h('i.dot'), stateName(server)),
          h('p.badge', `Minecraft ${paper.version}`),
          on && server.ready && h('p.badge', 'On for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt))))),
      h('div.row', powerButtons()),
      startingPanel()),
    sharedHint(),
    waitingWorlds.length > 0 && server.state === 'stopped' && h('p.hint', `${waitingWorlds.length === 1 ? 'One world is' : `${waitingWorlds.length} worlds are`} made at the next start${app.state.waitingNoLobby ? '' : ', and a lobby where players choose between them'}. This can take some minutes.`),
    waiting > waitingWorlds.length && features && server.state === 'stopped' && h('p.hint', `${waiting - waitingWorlds.length} ${waiting - waitingWorlds.length === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    howToJoinPanel(),
    lastLinesPanel(),
    phoneCard(),
    statsPanel(),
    todo.length > 0 && h('div.panel.lines.todo', { id: 'todo' }, h('h2', 'Worth doing now'), todo.map(([text, label, run]) => h('div.line', h('span', text), h('button.small', { onclick: run }, label)))),
    h('div.columns',
      h('div.panel', h('h2', 'Who is playing'),
        server.players.length ? h('ul.plain', server.players.map(onlinePlayer))
          : h('p.help', on ? 'Nobody is on right now.' : server.state === 'stopped' ? 'The server is off.' : 'Nobody can join yet.')),
      worlds && h('div.panel', h('h2', 'Worlds'), h('ul.plain', worlds.list.filter((one) => !one.removed).map((one) => h('li',
        h('button.link', { onclick: () => { app.values.world = one.id; go('worlds'); } }, one.name), on && h('span.help', one.online === 1 ? ' 1 player' : ` ${one.online} players`))))),
      backupPanel(backups, busy, server),
      h('div.panel', h('h2', 'Discord bot'),
        h('p.help', !bot ? 'Not connected.' : on ? `${bot.name} is set up and runs with the server.` : `${bot.name} is set up. It is online while the server is.`),
        h('button.link', { onclick: () => go('discord') }, bot ? 'Discord settings' : 'Connect a bot'))),
    on && loadPanel(),
    widgetPanel());
}

/** While it starts: what is happening, how long it takes, and that nobody can join yet. */
function startingPanel() {
  const { server, waitingWorlds } = app.state;
  if (server.state !== 'starting' && (server.state !== 'running' || server.ready)) return null;
  const building = server.first || waitingWorlds.length > 0;
  return h('div.coming', { id: 'coming', role: 'status' },
    h('p', h('strong', building ? 'Your worlds are still being built. Nobody can join yet.' : 'Starting. Nobody can join yet.')),
    h('progress', { max: 100, value: startedSoFar() }),
    h('p.help', h('span', { id: 'coming-left' }, startLeft()), h('span', ' You get a message when players can join.')));
}

function startLeft() {
  const { startedAt, expectedMs } = app.state.server;
  const left = startedAt + expectedMs - Date.now();
  return left > 0 ? `Ready in ${roughly(left)}.` : 'It takes a little longer than usual.';
}

/** Never full before it is ready: the time is a guess. */
const startedSoFar = () => Math.min(95, Math.round(((Date.now() - app.state.server.startedAt) / (app.state.server.expectedMs || 1)) * 100));

setInterval(() => {
  if (!$('coming-left')) return;
  $('coming-left').textContent = t(startLeft());
  $('coming').querySelector('progress').value = startedSoFar();
}, 1000);

const LAST_LINES = 5;

/** The end of the console, for a quick look. Remembered on this computer whether it is unfolded. */
function lastLinesPanel() {
  const open = localStorage.getItem('last-lines') !== 'closed';
  return h('div.panel.last-lines',
    h('div.line', h('button.expand', { id: 'last-lines', 'aria-expanded': String(open), onclick: () => { localStorage.setItem('last-lines', open ? 'closed' : 'open'); render(); } }, h('strong', 'Console'),
      !open && h('span.help', { id: 'last-line' }, raw(app.lines.at(-1) || ''))),
    h('button.link', { onclick: () => go('console') }, 'Open the console')),
    open && (app.lines.length ? h('div.log', { id: 'last-log' }, app.lines.slice(-LAST_LINES).map(logLine)) : h('p.help', 'What the server says shows here.')));
}

function drawLastLines() {
  if (app.page !== 'home') return;
  $('last-log')?.replaceChildren(...app.lines.slice(-LAST_LINES).map(logLine));
  if ($('last-line')) $('last-line').textContent = app.lines.at(-1) || '';
}

const BACKUP_DAYS = 3;

/** What the launcher notices about this server, the most pressing first: [what, button, what the button does]. */
function homeTodo() {
  const { server, settings, bot, whitelist, backups, updates, canUpdate } = app.state;
  const to = (page) => () => go(page);
  const { tps } = (server.state === 'running' && app.values.stats) || {};
  const age = backups.length ? (Date.now() - new Date(backups[0].created)) / 86_400_000 : null;
  return [
    typeof tps === 'number' && tps < 15 && ['The server is lagging. A shorter view distance helps most.', 'Server settings', to('settings')],
    settings['online-mode'] === 'false' && !passwordLoginOn() && ['Anyone can join under any name. Switch on password login.', 'Fix', to('settings')],
    settings['white-list'] === 'true' && whitelist.length < 2 && ['Only people you allow can join, and nobody else is allowed yet.', 'Allow friends', to('players')],
    updates?.launcher && [`A newer launcher is out: ${updates.launcher.version}.`, canUpdate ? 'Update' : 'Download', to('settings')],
    updates?.plugin && [`A newer Cubora is out: ${updates.plugin}.`, 'Updates', to('settings')],
    updates?.build && ['A newer Paper for your Minecraft is out.', 'Updates', to('settings')],
    age !== null && age > BACKUP_DAYS && [`The last backup is ${Math.floor(age)} days old.`, 'Backups', to('backups')],
    !bot && ['Your Discord bot is not connected yet.', 'Connect', to('discord')],
  ].filter(Boolean);
}

function backupPanel(backups, busy, server) {
  return h('div.panel', h('h2', 'Last backup'),
    h('p.help', backups.length ? `${when(backups[0].created)} · ${size(backups[0].size)}` : 'None yet.'),
    h('div.row', h('button.small', { id: 'backup-now', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: async (event) => {
      if (await act(event, async () => { await call('backup'); return true; })) notice('ok', 'Backup made.');
    } }, 'Back up now'), h('button.link', { onclick: () => go('backups') }, 'All backups')));
}

/** The IP first, then everything else somebody needs to join, each with a button to copy it. */
function howToJoinPanel() {
  const { addresses, servers, friends, bedrock, paper, settings, server } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const lan = addresses.lan[0];
  const row = (name, note, ...values) => h('div.line.way-in', h('div', h('strong', name), note && h('p.help', note)), h('div.row', values));
  const settled = ['on', 'waiting'].includes(friends.phase) && friends.address;
  const phones = bedrock.on && bedrock.online && friends.phase !== 'off' && friends.bedrock.address;
  return h('div.panel.lines', { id: 'how-to-join' },
    h('header.line', h('h2', 'How to join'), h('button.link', { onclick: () => go('join') }, 'More about joining')),
    h('div.line.way-in.ip', { id: 'home-ip' }, h('div', h('strong', 'IP:'), h('p.help', settled ? 'For friends anywhere. Java Edition: Multiplayer, Add Server' : 'Works only on your Wi-Fi so far')),
      h('div.row', settled ? copyable(friends.address) : lan ? copyable(`${lan}${port}`) : copyable(`localhost${port}`))),
    !settled && h('div.join-status', friendsStatus()),
    h('div.line.way-in.ip', { id: 'home-bedrock' }, h('div', h('strong', 'Bedrock:'), h('p.help', phones ? 'For phones, consoles and Windows, from anywhere' : bedrock.on ? 'For phones, consoles and Windows. Works only on your Wi-Fi so far' : 'For phones, consoles and Windows. Switched off so far')),
      h('div.row', bedrock.on && (phones || lan) && [copyable(phones || lan), h('span', 'Port'), copyable(String(bedrock.port))],
        !phones && getBedrockButton())),
    row('Minecraft version', 'Everyone needs this version', copyable(paper.version)),
    row('You, on this computer', 'Java Edition, also without internet', copyable(`localhost${port}`)),
    settled && lan && row('Others on your Wi-Fi', 'A little faster than the address for friends', copyable(`${lan}${port}`)),
    settled && settings['white-list'] !== 'true' && h('p.help', 'Anyone who knows the address can join. ', h('button.link', { onclick: () => go('players') }, 'Let in only people you allow')),
    settings['white-list'] === 'true' && h('p.help', 'Only people you allow can join. ', h('button.link', { onclick: () => go('players') }, 'Allow your friends')),
    server.state === 'stopped' && h('p.help', 'All of them work once the server is on.'),
    servers.length > 1 && port && h('p.help', `The number after the colon is the port. Each of your servers has its own; this one uses ${addresses.port}.`));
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
  const busy = worlds.filter((one) => one.players || one.chunks || one.things);
  const empty = worlds.filter((one) => !busy.includes(one));
  return h('div.panel', { id: 'load' }, h('h2', 'What each world costs'),
    busy.length > 0 && h('table.load',
      h('thead', h('tr', ['World', 'Share', 'Players', 'Chunks', 'Creatures and items'].map((name) => h('th', name)))),
      h('tbody', busy.map((one) => {
        const bar = h('div.bar', h('i'));
        bar.firstChild.style.width = `${one.share}%`;
        return h('tr', { title: one.busiest ? `Most around ${one.busiest} (${one.near})` : '' },
          h('td', one.name), h('td.share', bar, h('span', `${one.share}%`)), h('td', one.players), h('td', one.chunks), h('td', one.things));
      }))),
    empty.length > 0 && h('p.help', `Nothing loaded in ${empty.map((one) => one.name).join(', ')}.`),
    h('p.help', 'The share is an estimate from loaded chunks, creatures and items; Minecraft does not measure worlds. Hold the mouse over a world to see who it is busiest around.'));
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
    h('label.line', h('span', h('strong', 'Desktop widget'), h('span.help.block', 'A small window with the server, players, lag, memory and IP. It stays on your desktop. Drag it where you like.')),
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
