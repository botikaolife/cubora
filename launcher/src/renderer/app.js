'use strict';

/* Holds what the window knows, and draws the current page again whenever something changes. */

const app = { state: null, page: 'home', lines: [], progress: null, values: {}, history: [], historyAt: 0 };

const PAGES = {
  welcome: { draw: welcomePage },
  setup: { draw: setupPage },
  home: { draw: homePage, name: 'Home' },
  players: { draw: playersPage, name: 'Players' },
  world: { draw: worldPage, name: 'World' },
  features: { draw: featuresPage, name: 'Features' },
  console: { draw: consolePage, name: 'Console' },
  discord: { draw: discordPage, name: 'Discord bot' },
  join: { draw: joinPage, name: 'How friends join' },
  backups: { draw: backupsPage, name: 'Backups' },
  settings: { draw: settingsPage, name: 'Server settings' },
  updates: { draw: updatesPage, name: 'Updates' },
  hosting: { draw: hostingPage, name: 'Hosting provider' },
};

const STEP_NAMES = { java: 'Downloading Java', paper: 'Downloading Paper', plugin: 'Installing Cubora', backup: 'Making a backup' };
const JOB_NAMES = { install: 'Installing', start: 'Starting', backup: 'Making a backup', restore: 'Restoring the backup', update: 'Updating' };

function go(page) {
  clearProblems();
  app.page = page;
  if (page === 'world') act(null, () => call('readWorld'));
  if (page === 'updates' && !app.state.updates && !app.state.busy) act(null, () => call('checkUpdates'));
  render(true);
  $('page').focus({ preventScroll: true });
}

function drawNav() {
  const nav = $('nav');
  const { installed, server } = app.state;
  nav.hidden = !installed;
  if (!installed) return;
  nav.replaceChildren(
    h('div.brand', h('img', { src: 'logo.svg', alt: '' }), h('span', 'Cubora')),
    ...Object.entries(PAGES).filter(([, page]) => page.name).map(([id, page]) => h('button', {
      id: `nav-${id}`, 'aria-current': id === app.page ? 'page' : undefined, onclick: () => go(id),
    }, page.name, id === 'players' && server.players.length > 0 && h('span.count', String(server.players.length)))),
    h('p.state', { className: `state ${server.state}` }, h('i.dot'), STATES[server.state]),
  );
}

function drawWork() {
  const { busy } = app.state;
  const box = $('work');
  box.hidden = !busy;
  if (!busy) return;
  const { step, done = 0, total = 0 } = app.progress || {};
  box.replaceChildren(
    h('span', STEP_NAMES[step] || JOB_NAMES[busy] || 'Working'),
    total ? h('progress', { value: done, max: total }) : h('progress'),
    h('span.help', total ? `${size(done)} of ${size(total)}` : ''),
  );
}

/** Draws everything again. Focus, cursor and scroll position stay, unless it is a new page. */
function render(fresh = false) {
  if (!app.state) return;
  if (!app.state.installed && !['welcome', 'setup', 'hosting'].includes(app.page)) app.page = 'welcome';
  if (app.state.installed && ['welcome', 'setup'].includes(app.page)) app.page = 'home';
  drawNav();
  drawWork();
  const page = $('page');
  const focused = document.activeElement?.id;
  const range = ['text', 'search', 'password'].includes(document.activeElement?.type) ? [document.activeElement.selectionStart, document.activeElement.selectionEnd] : null;
  const top = page.scrollTop;
  const log = $('log');
  const logTop = log && log.scrollTop + log.clientHeight < log.scrollHeight - 40 ? log.scrollTop : null;
  page.replaceChildren(PAGES[app.page].draw());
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

window.minecord.on('state', (state) => {
  const typing = document.activeElement?.closest?.('.settings') && ['text', 'number'].includes(document.activeElement.type);
  const started = app.state?.server.state !== 'running' && state.server.state === 'running';
  app.state = state;
  if (started && app.page === 'world') act(null, () => call('readWorld'));
  if (typing) { drawNav(); drawWork(); } // a half-typed value must not be thrown away
  else render();
});
window.minecord.on('lines', addLines);
window.minecord.on('progress', (progress) => {
  const step = app.progress?.step;
  app.progress = progress;
  drawWork();
  if (app.page === 'setup' && progress?.step !== step) render();
});
window.minecord.on('notice', ({ kind, text }) => notice(kind, text));

setInterval(() => {
  if ($('uptime')) $('uptime').textContent = duration(Date.now() - app.state.server.startedAt);
}, 30_000);

(async () => {
  app.lines = await call('lines');
  app.state = await call('state');
  render(true);
})();
