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
  if (ms < 10_000) return 'less than 10 seconds';
  if (ms < 55_000) return `about ${Math.ceil(ms / 10_000) * 10} seconds`;
  const minutes = Math.round(ms / 60_000);
  return minutes <= 1 ? 'about a minute' : `about ${minutes} minutes`;
}

/**
 * Follows one step to know its speed. A download is measured over the last seconds only, because the internet changes;
 * other work takes the speed of the last time as the first guess.
 */
function followStep(progress) {
  const { step, done = 0, total = 0 } = progress || {};
  if (!progress) {
    app.pace = null;
    return;
  }
  const now = Date.now();
  const download = DOWNLOADS.includes(step);
  const key = `speed-${step}`;
  if (app.pace?.step !== step || app.pace.total !== total || done < app.pace.done) {
    app.pace = { step, total, done, moved: now, seen: [[now, done]], speed: download ? 0 : remembered(key) };
  }
  const pace = app.pace;
  if (done > pace.done) Object.assign(pace, { done, moved: now });
  if (now - pace.seen.at(-1)[0] >= 500) pace.seen.push([now, done]);
  while (pace.seen.length > 1 && now - pace.seen[1][0] >= 8000) pace.seen.shift();
  const [from, had] = pace.seen[0];
  if (now - from >= 3000 && done > had) {
    pace.speed = (done - had) / (now - from);
    if (!download && done >= total * 0.9) localStorage.setItem(key, String(pace.speed));
  }
}

/** How much of it is there, and how long the rest takes, as far as that can be told. */
function amountNote(done, total) {
  const amount = `${size(done)} of ${size(total)} (${Math.min(100, Math.floor((done / total) * 100))}%)`;
  if (done >= total) return amount;
  const { pace } = app;
  if (pace && DOWNLOADS.includes(pace.step) && Date.now() - pace.moved > 5000) return `${amount}, waiting for the internet`;
  return `${amount}, ${pace?.speed ? `${roughly((total - done) / pace.speed)} left` : 'working out the time…'}`;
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
  const note = total ? amountNote(done, total)
    : done && DOWNLOADS.includes(step) ? `${size(done)} so far`
      : busy !== 'install' && usual > passed ? `${roughly(usual - passed)} left` : '';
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
