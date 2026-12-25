'use strict';

/*
 * The frame around the launcher's page: which computers this phone can control, connecting to a new one, and running
 * the page of the chosen one in a sandbox. The keys stay here.
 */

const KEPT = 'cubora-computers';
const APP = 'io.github.botikaolife.cubora';
const inApp = /CuboraApp\//.test(navigator.userAgent);
const apple = /iPhone|iPad|iPod/.test(navigator.userAgent) || (/Macintosh/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);
const installed = inApp || navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
const INVITATION = /#pair=([\w-]{43})\.([\w-]{43})/;

const $ = (id) => document.getElementById(id);
function h(tag, props = {}, ...children) {
  const [name, ...classes] = tag.split('.');
  const element = Object.assign(document.createElement(name), props);
  if (classes.length) element.className = classes.join(' ');
  element.append(...children.flat().filter(Boolean));
  return element;
}

/* ---- what is kept ---- */

let computers = [];

/* iPhones keep the storage of a page on the home screen apart from Safari's, so there the keys travel in its address. */
function keep() {
  try { localStorage.setItem(KEPT, JSON.stringify(computers)); } catch { /* private window: works until it is closed */ }
  const hash = apple && computers.length ? `#have=${computers.map((one) => [one.id, one.key, one.beacon, encodeURIComponent(one.name).replace(/\./g, '%2E')].join('.')).join(',')}` : '';
  history.replaceState(null, '', location.pathname + hash);
}

function remember() {
  try { computers = JSON.parse(localStorage.getItem(KEPT)) || []; } catch { /* as above */ }
  const have = /^#have=(.+)$/.exec(location.hash)?.[1];
  for (const text of have ? have.split(',') : []) {
    const [id, key, beacon, name] = text.split('.');
    if (/^[0-9a-f]{12}$/.test(id) && /^[\w-]{43}$/.test(key) && /^[\w-]{43}$/.test(beacon) && !computers.some((one) => one.id === id)) computers.push({ id, key, beacon, name: decodeURIComponent(name || 'Computer') });
  }
}

const quiet = {
  get: () => { try { return localStorage.getItem('quiet') === 'yes'; } catch { return false; } },
  set: (value) => { try { localStorage.setItem('quiet', value ? 'yes' : 'no'); } catch { /* as above */ } },
};

/* ---- the pages of the app itself ---- */

let shown = 0; // what still loads for an earlier page is dropped

function show(...content) {
  shown += 1;
  document.body.classList.remove('running');
  document.querySelector('iframe')?.remove();
  $('page').hidden = false;
  $('page').replaceChildren(...content.flat().filter(Boolean));
}

const logo = () => h('img.logo', { src: 'logo.svg', alt: '' });

function home(problem) {
  const paste = h('input', { id: 'invitation', placeholder: 'Paste an invitation link', autocomplete: 'off', autocapitalize: 'off', spellcheck: false });
  const wrong = h('p.problem', { hidden: !problem, textContent: problem || '' });
  show(
    h('header', {}, logo(), h('h1', {}, computers.length ? 'My computers' : 'Control a Cubora server')),
    computers.length > 0 && h('div.list', {}, computers.map((one) => h('div.computer', {},
      h('button.open', { onclick: () => run(one) }, h('strong', {}, one.name)),
      h('button.forget', { onclick: () => sure(one) }, 'Forget')))),
    h('section', {}, h('h2', {}, computers.length ? 'Add another one' : 'Connect'),
      h('p', {}, 'On the computer, open the Cubora Launcher, choose Phone control and scan the code with your camera. Or paste the link a friend sent you.'),
      h('form', { onsubmit: (event) => {
        event.preventDefault();
        const found = INVITATION.exec(paste.value);
        if (found) { invitation(found[1], found[2]); return; }
        wrong.textContent = 'This is not a Cubora invitation. Copy the whole link.';
        wrong.hidden = false;
      } }, paste, h('button.primary', {}, 'Connect'))),
    wrong,
    !installed && installHint());
}

function installHint() {
  if (apple) return h('p.small', {}, 'To have this like an app: tap Share, then Add to Home Screen. Connect first, so that the app knows your computer.');
  return h('p.small', {}, 'To have this like an app: open the menu of the browser and choose Install or Add to Home Screen.');
}

function sure(one) {
  show(h('header', {}, h('h1', {}, `Forget ${one.name}?`)), h('p', {}, 'This phone can not control it any more. To use it again you need a new code or invitation.'),
    h('div.row', {}, h('button', { onclick: () => home() }, 'Cancel'), h('button.danger', { onclick: () => forget(one) }, 'Forget')));
}

function forget(one) {
  computers = computers.filter((other) => other !== one);
  try { localStorage.removeItem(`cubora-page-${one.id}`); } catch { /* as above */ }
  keep();
  home();
}

const model = () => (/iPhone/.test(navigator.userAgent) ? 'iPhone' : apple ? 'iPad'
  : /Android [\d.]+; (?!K\))([^;)]{2,30})/.exec(navigator.userAgent)?.[1].replace(/ Build.*/, '') || (/Android/.test(navigator.userAgent) ? 'Android phone' : 'Browser'));

/** A link works once, so nothing happens before the button is pressed. */
function invitation(secret, beacon) {
  const wrong = h('p.problem', { hidden: true });
  const name = h('input', { id: 'who', value: model(), maxLength: 40, autocomplete: 'off' });
  const connect = h('button.primary', { id: 'connect', onclick: async () => {
    connect.disabled = true;
    connect.textContent = 'Connecting…';
    wrong.hidden = true;
    try {
      const one = await new Computer({ beacon }).pair(secret, name.value.trim() || model());
      computers.push(one);
      keep();
      navigator.storage?.persist?.().catch(() => {});
      run(one);
    } catch (error) {
      wrong.textContent = error.message;
      wrong.hidden = false;
      connect.disabled = false;
      connect.textContent = 'Try again';
    }
  } }, 'Connect');
  show(h('header', {}, logo(), h('h1', {}, 'Control a Cubora server')),
    h('p', {}, 'You were invited to control a Minecraft server from this phone. Only accept this from someone you know.'),
    h('label', {}, h('span', {}, 'Your name, so that they know who this is'), name), connect,
    /Android/.test(navigator.userAgent) && !inApp && h('a.button', { id: 'in-app', href: `intent://pair/${secret}.${beacon}#Intent;scheme=cubora;package=${APP};end` }, 'Open in the Cubora app'),
    wrong, h('button.quiet', { onclick: () => home() }, 'Cancel'));
}

/* ---- running the page of a launcher ---- */

/** The launcher sends its page once for each version; it is kept here. */
async function pageOf(one, link) {
  const place = `cubora-page-${one.id}`;
  let saved = null;
  try { saved = JSON.parse(localStorage.getItem(place)); } catch { /* as above */ }
  const { value } = await link.send('page', null, [saved?.tag]);
  if (!value.scripts) return saved;
  try { localStorage.setItem(place, JSON.stringify(value)); } catch { /* full: fetched each time */ }
  return value;
}

async function run(one) {
  show(h('header', {}, logo(), h('h1', {}, one.name)), h('p', { id: 'doing' }, 'Looking for the launcher…'), h('button', { onclick: () => home() }, computers.length > 1 ? 'My computers' : 'Back'));
  const mine = shown;
  const link = new Computer(one);
  let page = null;
  while (!page) {
    try {
      page = await pageOf(one, link);
    } catch (error) {
      if (shown !== mine) return;
      if (error.kind === 'gone') { home(`${one.name} does not know this phone any more. Ask for a new code.`); return; }
      $('doing').textContent = 'The launcher does not answer. The computer has to be on, with the launcher open. This page tries again by itself.';
      await new Promise((resolve) => { setTimeout(resolve, 5000); });
    }
    if (shown !== mine) return;
  }
  const frame = h('iframe', { src: 'frame.html', title: one.name });
  frame.setAttribute('sandbox', 'allow-scripts allow-forms');
  const answer = async (data) => {
    const reply = (what) => frame.contentWindow?.postMessage({ id: data.id, ...what }, '*');
    try {
      reply({ answer: await link.send(String(data.action), data.server, data.args) });
    } catch (error) {
      reply({ error: { message: error.message, kind: error.kind } });
    }
  };
  frame.hear = (data) => {
    if (data.ready) frame.contentWindow.postMessage({ begin: { page, quiet: quiet.get() } }, '*');
    else if (data.id) answer(data);
    else if ('quiet' in data) quiet.set(data.quiet === true);
    else if (data.vibrate) navigator.vibrate?.(data.vibrate);
    else if (data.copy) navigator.clipboard?.writeText(String(data.copy)).catch(() => {});
    else if (data.open && /^https:\/\//.test(data.open)) window.open(data.open, '_blank', 'noopener');
    else if (data.leave) home();
    else if (data.forget) forget(one);
  };
  $('page').hidden = true;
  document.body.classList.add('running');
  document.body.append(frame);
}

addEventListener('message', ({ source, data }) => {
  const frame = document.querySelector('iframe');
  if (frame && source === frame.contentWindow && data && typeof data === 'object') frame.hear(data);
});

/* ---- start ---- */

function start() {
  const found = INVITATION.exec(location.hash);
  if (!found) remember();
  else if (!computers.length) remember();
  keep();
  if (found) invitation(found[1], found[2]);
  else if (computers.length === 1) run(computers[0]);
  else home();
}

// Not on iPhones: there the icon must keep the address with the keys, and a manifest replaces it.
if (!apple && !inApp) document.head.append(h('link', { rel: 'manifest', href: 'manifest.json' }));
if (!inApp && 'serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('offline.js').catch(() => {});
addEventListener('hashchange', () => { if (INVITATION.test(location.hash)) start(); });
start();
