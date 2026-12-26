'use strict';

/* What is being done right now, in the middle of the window, and how long it will take. */

const STEP_NAMES = { copy: 'Copying your server', java: 'Downloading Java', paper: 'Downloading Paper', addon: 'Downloading', plugin: 'Installing Cubora', backup: 'Making a backup', pack: 'Packing the server', unpack: 'Unpacking the server', send: 'Uploading the world for your friends', fetch: 'Fetching the newest world', launcher: 'Downloading the new launcher' };
const JOB_NAMES = { install: 'Installing', start: 'Starting', backup: 'Making a backup', restore: 'Restoring the backup', update: 'Updating', world: 'Making a world', plugin: 'Adding the plugin', bedrock: 'Getting phones and consoles ready', delete: 'Deleting the server', resourcepack: 'Checking the resource pack', receive: 'Unpacking the server', pack: 'Packing the server', share: 'Sharing the world', check: 'Looking for updates' };
/* These come over the internet, so they share one speed. */
const DOWNLOADS = ['java', 'paper', 'addon', 'fetch', 'launcher', 'send'];
/* These take minutes and the home page tells about them, so they stay out of the way. */
const ASIDE = ['start', 'world'];

const remembered = (key) => Number(localStorage.getItem(key)) || 0;

/** "about 2 minutes": rounded, because it is a guess. */
function roughly(ms) {
  if (ms < 10_000) return 'a few seconds';
  if (ms < 55_000) return `about ${Math.ceil(ms / 10_000) * 10} seconds`;
  const minutes = Math.round(ms / 60_000);
  return minutes <= 1 ? 'about a minute' : `about ${minutes} minutes`;
}

/** Follows one step to know its speed. The speed of the last time is the first guess. */
function followStep(progress) {
  const { step, done = 0, total = 0 } = progress || {};
  const key = `speed-${DOWNLOADS.includes(step) ? 'internet' : step}`;
  const now = Date.now();
  if (!progress) app.pace = null;
  else if (app.pace?.step !== step || app.pace.total !== total) app.pace = { step, total, from: now, done, speed: remembered(key) };
  else if (now - app.pace.from > 1500 && done > app.pace.done) {
    app.pace.speed = (done - app.pace.done) / (now - app.pace.from);
    if (done >= total * 0.9) localStorage.setItem(key, String(app.pace.speed));
  }
}

const workNow = () => (app.updatingLauncher ? 'update' : app.state.installing ? 'install' : app.state.receiving ? 'receive' : app.state.busy || (app.checking ? 'check' : null));

/** { title, note, done, total } of what is being done, or null. */
function workText() {
  const busy = workNow();
  if (!busy) return null;
  const { step, name, done = 0, total = 0 } = app.progress || {};
  const title = name ? `Making the world ${name}` : (busy === 'bedrock' && step === 'addon' ? 'Downloading Geyser and Floodgate' : STEP_NAMES[step]) || JOB_NAMES[busy] || 'Working';
  const usual = remembered(`took-${busy}`);
  const passed = Date.now() - (app.workSince || Date.now());
  const left = total && app.pace?.speed ? (total - done) / app.pace.speed : !total && busy !== 'install' && usual > passed ? usual - passed : null;
  const note = [total ? `${size(done)} of ${size(total)}` : null, left !== null && (total ? done < total : true) ? `${roughly(left)} left` : null].filter(Boolean).join(', ');
  return { busy, title, note, done, total };
}

/** The same as a line inside a page. drawWork keeps it moving. */
function workLine() {
  const line = h('div.work-line', h('p'), h('progress'), h('p.help'));
  fillWork(line, workText() || { title: 'One moment…', note: '' });
  return line;
}

function fillWork(box, { title, note, done, total }) {
  const [head, bar, below] = [box.querySelector('p'), box.querySelector('progress'), box.querySelector('p.help')];
  head.textContent = t(title);
  below.textContent = t(note);
  if (total) Object.assign(bar, { max: total, value: done });
  else bar.removeAttribute('value');
}

function drawWork() {
  const box = $('work');
  const work = workText();
  if (work?.busy !== app.workKind) {
    if (app.workKind && app.workSince && app.workKind !== 'install') localStorage.setItem(`took-${app.workKind}`, String(Date.now() - app.workSince));
    Object.assign(app, { workKind: work?.busy, workSince: Date.now(), workSmall: ASIDE.includes(work?.busy) });
    if (work) app.said = null;
  }
  const lines = document.querySelectorAll('.work-line');
  if (work) for (const line of lines) fillWork(line, work);
  // The page itself shows it, or there is nothing.
  box.hidden = (!work && !app.said) || lines.length > 0;
  if (box.hidden) return;
  box.className = app.workSmall && work ? 'middle aside' : 'middle';
  if (!work) {
    if (box.dataset.shows !== 'said') box.replaceChildren(h('p', app.said), h('button.small', { onclick: () => { app.said = null; drawWork(); } }, 'OK'));
    box.dataset.shows = 'said';
    return;
  }
  if (box.dataset.shows !== 'work') { // built once, so that a click on the button is not lost between two updates
    box.replaceChildren(h('p'), h('progress'), h('p.help'), h('button.link', { id: 'work-aside', onclick: () => { app.workSmall = !app.workSmall; drawWork(); } }));
    box.dataset.shows = 'work';
  }
  fillWork(box, work);
  $('work-aside').textContent = t(app.workSmall ? 'Show' : 'Move aside');
}

/** A short answer in the middle, where the question was shown. */
function sayInTheMiddle(text) {
  app.said = text;
  $('work').dataset.shows = '';
  drawWork();
  setTimeout(() => { if (app.said === text) { app.said = null; drawWork(); } }, 6000);
}

setInterval(() => { if (app.state && workNow()) drawWork(); }, 1000);
