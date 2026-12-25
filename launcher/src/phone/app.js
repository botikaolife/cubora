'use strict';

/* The phone's own frame around the launcher's pages: tabs, the way back, and asking for news. */

const app = { phone: true, state: null, page: 'deck', lines: [], progress: null, values: {}, history: [], historyAt: 0, server: undefined, tag: null, notice: null, trouble: null };

const TABS = { deck: ['server', 'Server'], people: ['users', 'Players'], world: ['globe', 'World'], numbers: ['activity', 'Performance'], more: ['ellipsis', 'More'] };

/* What is not a tab is one of the launcher's pages, opened from the tab named under "under". */
const PAGES = {
  deck: { draw: deckTab },
  world: { draw: worldTab, open: readWorlds },
  people: { draw: peopleTab },
  numbers: { draw: numbersTab, open: readNumbers },
  more: { draw: moreTab },
  servers: { draw: serversTab, under: 'deck' },
  players: { draw: playersPage, under: 'people' },
  worlds: { draw: worldsPage, under: 'more', open: readWorlds },
  features: { draw: featuresPage, under: 'more', open: readSettings },
  kit: { draw: kitPage, under: 'more', open: readKit },
  plugins: { draw: pluginsPage, under: 'more', open: readPlugins },
  console: { draw: consolePage, under: 'more', open: readLines },
  backups: { draw: backupsPage, under: 'more' },
  settings: { draw: settingsPage, under: 'more', open: () => !app.state.updates && !app.state.busy && act(null, () => call('checkUpdates')) },
};

const EVERY = phoneLink.far ? 2500 : 1500;

/* ---- the same actions as in the launcher's window ---- */

/** Without https a page may not use the clipboard directly. */
function copyText(text) {
  if (phoneLink.copy) return phoneLink.copy(text);
  const box = h('textarea', { value: text, readOnly: true });
  ($('dialog').open ? $('dialog') : document.body).append(box);
  box.select();
  const done = document.execCommand('copy');
  box.remove();
  if (!done) throw new Error('Hold your finger on the text to copy it.');
  return undefined;
}

function openPage(url) {
  if (phoneLink.openPage) phoneLink.openPage(url);
  else location.href = url;
}

const HERE = {
  copy: copyText,
  portClash: () => null, // starting says itself what is wrong
  openLink: async (name) => { openPage((await phoneLink.send('link', null, [name])).value); },
};

window.cubora = {
  async call(action, ...args) {
    if (Object.hasOwn(HERE, action)) return HERE[action](...args);
    const { value, late } = await phoneLink.send(action, app.state.open, args);
    if (late) notice('ok', 'This takes a while. It goes on, and you hear when it is done.');
    look();
    return late ? undefined : value;
  },
};

/* ---- drawing ---- */

function go(page) {
  if (!Object.hasOwn(PAGES, page)) {
    notice('warn', 'This only works on the computer.');
    return;
  }
  clearProblems();
  // The back button of the phone leaves a page, not the app.
  if (page !== app.page && PAGES[page].under) history.pushState({ page }, '');
  app.page = page;
  render(true);
  if (app.state.open) PAGES[page].open?.();
}

window.addEventListener('popstate', () => {
  if (!PAGES[app.page].under) return;
  app.page = PAGES[app.page].under;
  render(true);
});

function drawNav() {
  const nav = $('nav');
  nav.hidden = !app.state?.open || Boolean(app.trouble);
  if (nav.hidden) return;
  const here = PAGES[app.page].under || app.page;
  const count = app.state.server.players.length;
  nav.replaceChildren(...Object.entries(TABS).map(([id, [picture, name]]) => h('button', { id: `nav-${id}`, 'aria-current': id === here ? 'page' : undefined, onclick: () => go(id) },
    h('span.icon', icon(picture), id === 'people' && count > 0 && h('b', String(count))), h('span', name))));
}

const JOBS = { start: 'Starting', backup: 'Making a backup', restore: 'Restoring the backup', update: 'Updating', world: 'Making a world', plugin: 'Adding the plugin', resourcepack: 'Checking the resource pack', share: 'Sharing the world', pack: 'Packing the server' };

function drawWork() {
  const { busy } = app.state || {};
  const { done = 0, total = 0 } = app.progress || {};
  $('work').hidden = !busy || Boolean(app.trouble);
  if (busy) $('work').replaceChildren(h('span', JOBS[busy] || 'Working'), total ? h('progress', { value: done, max: total }) : h('progress'));
}

function render(fresh = false) {
  if (app.trouble || !app.state) {
    $('page').replaceChildren(troublePage());
    drawNav();
    drawWork();
    return;
  }
  document.documentElement.dataset.theme = app.state.app.theme;
  document.documentElement.lang = (app.state.app.language || 'en').replace('_', '-');
  if (!app.state.open) app.page = 'servers';
  drawNav();
  drawWork();
  app.stale = false;
  const page = $('page');
  const focused = document.activeElement?.id;
  const top = page.scrollTop;
  const { under } = PAGES[app.page];
  page.replaceChildren(...[under && app.state.open && h('button.back', { id: 'back', onclick: () => history.back() }, icon('chevron-left'), h('span', 'Back')), PAGES[app.page].draw()].filter(Boolean));
  page.scrollTop = fresh === true ? 0 : top;
  if ($('log')) $('log').scrollTop = $('log').scrollHeight;
  // A row of tabs that is wider than the screen shows the chosen one.
  for (const one of page.querySelectorAll('.tabs [aria-selected=true], .chips [aria-pressed=true]')) one.parentElement.scrollLeft = one.offsetLeft - one.parentElement.offsetLeft - 60;
  if (focused && fresh !== true) $(focused)?.focus({ preventScroll: true });
}

/** What to do when there is nothing to show. */
function troublePage() {
  const kind = app.trouble;
  if (!kind) return h('section.welcome', h('p.help', 'One moment…'));
  const gone = kind === 'gone';
  return h('section.welcome', h('img.logo', { src: phoneLink.logo || '/logo.svg', alt: '' }),
    h('h1', gone ? 'Pair this phone' : 'The launcher does not answer'),
    gone ? h('ol.steps', h('li', 'Open the Cubora Launcher on your computer.'), h('li', 'Open a server and choose Phone control in the menu.'), h('li', 'Press Pair a phone and scan the code with your camera.'))
      : h('ul.steps', h('li', 'Is the computer on, and the launcher open?'), phoneLink.far ? h('li', 'Is this phone online?') : [h('li', 'Is this phone on the same Wi-Fi?'), h('li', 'If the computer got a new address, scan the code again.')]),
    !gone && h('p.help', 'This page tries again by itself.'),
    phoneLink.leave && h('button.wide', { id: 'leave', onclick: () => phoneLink.leave() }, 'My computers'));
}

/* ---- news ---- */

function buzz(...pattern) {
  if (!phoneLink.quiet()) (phoneLink.vibrate || navigator.vibrate?.bind(navigator))?.(pattern);
}

/** Tells who came and went, and when the server went on or off. */
function tell(before, now) {
  if (!before?.open || before.open !== now.open) return;
  const names = (state) => state.server.players.map((player) => player.name);
  const [was, is] = [names(before), names(now)];
  const came = is.filter((name) => !was.includes(name));
  if (came.length) { notice('ok', `Joined: ${came.join(', ')}`); buzz(60); }
  const on = now.server.state;
  if (on === before.server.state) return;
  if (on === 'running') { notice('ok', 'The server is on.'); buzz(60); }
  else if (on === 'stopped') { notice('warn', 'The server is off.'); buzz(100, 60, 100); }
  else return;
  PAGES[app.page].open?.();
}

const typing = () => ['text', 'number', 'password', 'search', 'textarea', 'range', 'select-one'].includes(document.activeElement?.type) && Boolean(document.activeElement.closest('#page'));

document.addEventListener('focusout', () => setTimeout(() => { if (app.stale && !typing()) render(); }, 200));

let looking = null;

/** Asks what is new. One question at a time. */
function look() {
  looking ||= ask().finally(() => { looking = null; });
  return looking;
}

/** What is so now, also when a question from before is still on its way. */
async function lookAgain() {
  await looking;
  await look();
}

async function ask() {
  try {
    const { value } = await phoneLink.send('look', app.server, [{ tag: app.tag, notice: app.notice }]);
    const back = Boolean(app.trouble);
    app.trouble = null;
    app.progress = value.progress;
    app.tag = value.tag;
    app.notice = value.notice;
    value.notices.forEach((one) => notice(one.kind, one.text));
    if (value.state) {
      const before = app.state;
      app.state = value.state;
      app.server = value.state.open ?? undefined;
      if (app.state.app.language !== app.language) {
        app.language = app.state.app.language;
        useWords((await phoneLink.send('words')).value);
      }
      tell(before, app.state);
      app.stale = typing(); // a half-typed value or an open list must not be thrown away
      if (app.stale) drawNav();
      else render(!before);
    } else if (back) render(true);
    drawWork();
  } catch (error) {
    const kind = error.kind || 'away';
    if (kind === app.trouble) return;
    app.missed = kind === 'gone' ? 2 : (app.missed || 0) + 1;
    if (app.missed < 2) return; // Wi-Fi hiccups
    app.missed = 0;
    app.trouble = kind;
    render(true);
  }
}

async function readLines() {
  try {
    const { value } = await phoneLink.send('lines', app.state.open);
    const same = value.length === app.lines.length && value.at(-1) === app.lines.at(-1);
    app.lines = value;
    const log = $('log');
    if (same || app.page !== 'console' || !log) return;
    const atEnd = log.scrollTop + log.clientHeight >= log.scrollHeight - 40;
    log.replaceChildren(...value.map(logLine));
    if (atEnd) log.scrollTop = log.scrollHeight;
  } catch { /* the next look says what is wrong */ }
}

async function readStats() {
  if (app.state?.server?.state !== 'running') { app.values.stats = null; return; }
  try {
    app.values.stats = (await phoneLink.send('stats', app.state.open)).value;
    if (app.page === 'deck') $('stats')?.replaceWith(statsRow());
  } catch { /* as above */ }
}

let round = 0;
setInterval(() => {
  if (document.hidden || app.trouble === 'gone' || !phoneLink.paired()) return;
  look();
  round += 1;
  if (app.page === 'console') readLines();
  if (app.page === 'deck' && round % 4 === 1) readStats();
  if (app.page === 'numbers' && round % 5 === 1) readNumbers();
}, EVERY);
document.addEventListener('visibilitychange', () => { if (!document.hidden && phoneLink.paired()) look(); });

(async () => {
  render();
  const secret = /^#pair=([\w-]+)$/.exec(location.hash)?.[1];
  if (secret) await phoneLink.pair(secret).catch(() => {});
  phoneLink.remember();
  if (!phoneLink.paired()) {
    app.trouble = 'gone';
    render();
    return;
  }
  await look();
  readStats();
})();
// Scanned again while the page is open.
window.addEventListener('hashchange', () => { if (location.hash.startsWith('#pair=')) location.reload(); });
