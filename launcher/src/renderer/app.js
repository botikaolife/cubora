'use strict';

/* Holds what the window knows, and draws the current page again whenever something changes. */

const app = { state: null, page: 'add', lines: [], progress: null, values: {}, history: [], historyAt: 0 };

/* Pages with a name belong to the open server and are in the menu, in this order. */
const PAGES = {
  language: { draw: languagePage },
  servers: { draw: serversPage },
  add: { draw: addPage },
  bring: { draw: bringPage },
  friend: { draw: friendPage },
  setup: { draw: setupPage },
  hosting: { draw: hostingPage },
  home: { draw: homePage, name: 'Home', open: () => { readStats(); readShared(); readWidget(); lookForUpdates(); } },
  worlds: { draw: worldsPage, name: 'Worlds', group: 'game', open: readWorlds },
  features: { draw: featuresPage, name: 'Features', group: 'game', open: readSettings },
  plugins: { draw: pluginsPage, name: 'Plugins', group: 'game', open: readPlugins },
  // Not in the menu: each is opened from the page named under "under".
  kit: { draw: kitPage, name: 'Starter kit', under: 'features', open: readKit },
  sounds: { draw: soundsPage, name: 'Sounds', under: 'worlds' },
  players: { draw: playersPage, name: 'Players', group: 'friends' },
  join: { draw: joinPage, name: 'How friends join', group: 'friends' },
  share: { draw: sharePage, name: 'Share', group: 'friends', open: () => { readShared(); readPeople(); readSyncedFolders(); } },
  discord: { draw: discordPage, name: 'Discord bot', group: 'friends', open: openDiscordPage },
  console: { draw: consolePage, name: 'Console', group: 'server' },
  backups: { draw: backupsPage, name: 'Backups', group: 'server' },
  settings: { draw: settingsPage, name: 'Server settings', group: 'server', open: () => !app.state.updates && !app.state.busy && act(null, () => call('checkUpdates')) },
  phone: { draw: phonePage, name: 'Phone control', group: 'server', open: readPhone },
  developer: { draw: developerPage, name: 'Developer', group: 'server', open: readDeveloper },
  // Also there without an open server.
  launcher: { draw: launcherPage, name: 'Launcher', anywhere: true },
};

/** The folding parts of the menu, in this order. */
const MENU_PARTS = { game: 'Game', friends: 'Friends', server: 'Server' };

/** Which parts are unfolded, remembered on this computer. */
const unfolded = new Set(JSON.parse(localStorage.getItem('unfolded') || '[]'));

function foldMenu(group) {
  if (!unfolded.delete(group)) unfolded.add(group);
  localStorage.setItem('unfolded', JSON.stringify([...unfolded]));
  drawNav();
  $(`nav-group-${group}`).focus();
}

const STEP_NAMES = { copy: 'Copying your server', java: 'Downloading Java', paper: 'Downloading Paper', addon: 'Downloading', plugin: 'Installing Cubora', backup: 'Making a backup', pack: 'Packing the server', unpack: 'Unpacking the server', send: 'Sharing the world', fetch: 'Fetching the newest world', launcher: 'Downloading the new launcher' };
const JOB_NAMES = { install: 'Installing', start: 'Starting', backup: 'Making a backup', restore: 'Restoring the backup', update: 'Updating', world: 'Making a world', plugin: 'Adding the plugin', resourcepack: 'Checking the resource pack', receive: 'Unpacking the server', pack: 'Packing the server', share: 'Sharing the world' };

/** Where someone without an open server belongs. */
const startPage = () => (app.state.open ? 'home' : app.state.servers.length ? 'servers' : 'add');

function go(page) {
  clearProblems();
  app.page = page;
  render(true);
  PAGES[app.page].open?.();
  $('page').focus({ preventScroll: true });
}

/** Opens one server, or the list of them with null. */
async function openServer(id, event = null) {
  if (!(await act(event, async () => { await call('open', id); app.state = await call('state'); return true; }))) return;
  Object.assign(app, { values: {}, heads: {}, history: [], historyAt: 0, tour: null });
  go(startPage());
}

function drawNav() {
  const nav = $('nav');
  const { name, server, servers } = app.state;
  nav.hidden = !PAGES[app.page].name || !app.state.open;
  if (nav.hidden) return;
  const others = servers.filter((one) => one.id !== app.state.open && one.state !== 'stopped').length;
  const here = PAGES[app.page].under || app.page;
  const count = () => server.players.length > 0 && h('span.count', String(server.players.length));
  const item = ([id, page]) => h('button', {
    id: `nav-${id}`, 'aria-current': id === here ? 'page' : undefined, onclick: () => go(id),
  }, page.name, id === 'players' && count());
  const listed = Object.entries(PAGES).filter(([, page]) => page.name && !page.under);
  const part = ([group, title]) => {
    // The part with the page that shows is always open.
    const open = unfolded.has(group) || PAGES[here].group === group;
    return [h('button.group', { id: `nav-group-${group}`, 'aria-expanded': String(open), onclick: () => foldMenu(group) },
      h('span', title), !open && group === 'friends' && count()),
    open && listed.filter(([, page]) => page.group === group).map(item)];
  };
  nav.replaceChildren(...[
    h('div.brand', h('img', { src: 'logo.svg', alt: '' }), h('span', 'Cubora')),
    h('button.switcher', { id: 'nav-servers', title: 'Choose or add a server', onclick: () => openServer(null) },
      h('span', h('strong', raw(name)), h('span.help', others ? `All servers · ${others} more on` : 'All servers'))),
    item(['home', PAGES.home]),
    Object.entries(MENU_PARTS).map(part),
    item(['launcher', PAGES.launcher]),
    h('p.state', { className: `state ${server.state}` }, h('i.dot'), STATES[server.state]),
  ].flat(3).filter(Boolean));
}

function drawWork() {
  const busy = app.updatingLauncher ? 'update' : app.state.installing ? 'install' : app.state.receiving ? 'receive' : app.state.busy;
  const box = $('work');
  box.hidden = !busy;
  if (!busy) return;
  const { step, name, done = 0, total = 0 } = app.progress || {};
  box.replaceChildren(
    h('span', name ? `Making the world ${name}` : STEP_NAMES[step] || JOB_NAMES[busy] || 'Working'),
    total ? h('progress', { value: done, max: total }) : h('progress'),
    h('span.help', total ? `${size(done)} of ${size(total)}` : ''),
  );
}

/** Draws everything again. Focus, cursor and scroll position stay, unless it is a new page. */
function render(fresh = false) {
  if (!app.state) return;
  document.documentElement.dataset.theme = app.state.app.theme;
  // Until a language is chosen, that is the only page.
  if (!app.state.app.language) app.page = 'language';
  document.documentElement.lang = (app.state.app.language || 'en').replace('_', '-');
  const current = PAGES[app.page];
  if (current.name && !current.anywhere && !app.state.open) app.page = startPage();
  drawNav();
  drawWork();
  const page = $('page');
  const focused = document.activeElement?.id;
  const range = ['text', 'search', 'password'].includes(document.activeElement?.type) ? [document.activeElement.selectionStart, document.activeElement.selectionEnd] : null;
  const top = page.scrollTop;
  const log = $('log');
  const logTop = log && log.scrollTop + log.clientHeight < log.scrollHeight - 40 ? log.scrollTop : null;
  page.replaceChildren(...[tourBar(), PAGES[app.page].draw()].filter(Boolean));
  page.scrollTop = fresh === true ? 0 : top;
  if ($('log')) $('log').scrollTop = logTop ?? $('log').scrollHeight;
  if (focused && focused !== 'page' && fresh !== true) {
    const again = $(focused);
    again?.focus({ preventScroll: true });
    if (range && again?.setSelectionRange) again.setSelectionRange(...range);
  }
}

function addLines(fresh) {
  app.lines.push(...fresh);
  app.lines.splice(0, Math.max(0, app.lines.length - 3000));
  const log = $('log');
  if (!log) return;
  const atEnd = log.scrollTop + log.clientHeight >= log.scrollHeight - 40;
  log.append(...fresh.map(logLine));
  while (log.children.length > 3000) log.firstChild.remove();
  if (atEnd) log.scrollTop = log.scrollHeight;
}

/** Takes on the chosen language. */
async function speak() {
  app.language = app.state.app.language;
  useWords(await call('words'));
}

window.cubora.on('state', (state) => {
  const typing = document.activeElement?.closest?.('.settings, .setup') && ['text', 'number', 'password'].includes(document.activeElement.type);
  const started = app.state?.server?.state !== 'running' && state.server?.state === 'running';
  const installing = app.state?.installing !== state.installing;
  const botCame = !app.state?.botOnline && state.botOnline;
  app.state = state;
  if (state.app.language !== app.language) speak().then(() => render(true));
  if (started && app.page === 'worlds') readWorlds();
  if (started && app.page === 'kit') readKit();
  if (botCame && app.page === 'discord') readBotTab();
  if (started && app.page === 'home') readStats();
  if (typing && !installing) { drawNav(); drawWork(); } // a half-typed value must not be thrown away
  else render();
});
window.cubora.on('widget', (info) => {
  app.values.widget = info;
  if (app.page === 'home') render();
});
window.cubora.on('phone', (info) => {
  app.values.phone = info;
  if (app.page === 'phone') render();
});
window.cubora.on('record', (id) => { if (app.state?.sounds) recordAsked(id); });
window.cubora.on('lines', addLines);
window.cubora.on('reset', (lines) => {
  app.lines = lines;
  if (app.page === 'console') render();
});
window.cubora.on('progress', (progress) => {
  const step = app.progress?.step;
  app.progress = progress;
  if (!app.state) return;
  drawWork();
  if (app.page === 'setup' && app.state.installing && progress?.step !== step) render();
});
window.cubora.on('notice', ({ kind, text }) => notice(kind, text));

setInterval(() => { if (app.page === 'home' && app.state?.server?.state === 'running') readStats(); }, 5000);

setInterval(() => {
  if ($('uptime')) $('uptime').textContent = t(duration(Date.now() - app.state.server.startedAt));
}, 30_000);

(async () => {
  app.lines = await call('lines');
  app.state = await call('state');
  await speak();
  go(startPage());
})();
