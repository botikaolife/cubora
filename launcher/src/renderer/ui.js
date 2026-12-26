'use strict';

/* Small building blocks shared by all pages. */

/** h('button.primary', { onclick }, 'Start'): an element with classes, properties and children. Text is never read as HTML. */
function h(tag, props, ...children) {
  if (props === null || typeof props !== 'object' || props instanceof Node || Array.isArray(props)) {
    children.unshift(props);
    props = {};
  }
  const [name, ...classes] = tag.split('.');
  const element = document.createElement(name || 'div');
  if (classes.length) element.className = classes.join(' ');
  for (let [key, value] of Object.entries(props)) {
    if (value === undefined || value === null) continue;
    if (key === 'title' || key === 'placeholder' || key === 'aria-label') value = t(value);
    if (key in element && key !== 'list') element[key] = value;
    else if (value !== false) element.setAttribute(key, value === true ? '' : value);
  }
  // Every text the launcher shows passes here, which is where it gets its language. raw() keeps one as it is.
  element.append(...children.flat(3).filter((child) => child !== null && child !== undefined && child !== false).map((child) => (child instanceof Node ? child : t(String(child)))));
  return element;
}

/** A text that is somebody's own, such as a name or a line of the console: never translated. */
const raw = (text) => document.createTextNode(String(text));

const call = (action, ...args) => window.cubora.call(action, ...args);

const $ = (id) => document.getElementById(id);

function notice(kind, text) {
  const box = h(`div.notice.${kind}`, h('span', text), h('button.quiet', { title: 'Close', onclick: () => box.remove() }, '×'));
  $('notices').append(box);
  while ($('notices').children.length > 4) $('notices').firstChild.remove();
  setTimeout(() => box.remove(), kind === 'error' ? 20_000 : 7000);
}

/** An error belongs to what was just tried; it goes when the user moves on. */
function clearProblems() {
  for (const box of document.querySelectorAll('.notice.error')) box.remove();
}

/** Runs an action from a click; the button waits, and a problem is shown. Returns undefined when it failed. */
async function act(event, work) {
  const button = event?.currentTarget;
  if (button) button.disabled = true;
  try {
    return await work();
  } catch (error) {
    if (error.message !== 'Cancelled.') notice('error', error.message);
    return undefined;
  } finally {
    if (button) button.disabled = false;
  }
}

/** Resolves true when the user agrees. */
function confirmFirst({ title, text, yes, danger = false }) {
  const dialog = $('dialog');
  return new Promise((resolve) => {
    dialog.replaceChildren(
      h('h2', title),
      h('p', text),
      h('div.row.end',
        h('button', { onclick: () => dialog.close('no') }, 'Cancel'),
        h(`button.${danger ? 'danger' : 'primary'}`, { onclick: () => dialog.close('yes') }, yes)),
    );
    dialog.returnValue = '';
    dialog.onclose = () => resolve(dialog.returnValue === 'yes');
    dialog.showModal();
  });
}

function toggle({ id, checked, label, onchange, disabled }) {
  return h('input.switch', { id, type: 'checkbox', role: 'switch', checked, disabled, 'aria-label': label, onchange });
}

/** A labelled line of a form, with help text underneath. */
function field(label, control, help) {
  return h('label.field', h('span.label', label), control, help && h('span.help', help));
}

function select({ id, value, options, onchange }) {
  return h('select', { id, onchange }, options.map((one) => {
    const [key, text, off] = Array.isArray(one) ? one : [one, one[0].toUpperCase() + one.slice(1)];
    return h('option', { value: key, selected: key === value, disabled: off }, text);
  }));
}

function link(name, text) {
  return h('button.link', { type: 'button', onclick: (event) => act(event, () => call('openLink', name)) }, text);
}

function copyable(text) {
  return h('button.copy', {
    type: 'button',
    title: 'Copy',
    onclick: async (event) => {
      const button = event.currentTarget;
      await act(null, () => call('copy', text));
      button.classList.add('copied');
      setTimeout(() => button.classList.remove('copied'), 1500);
    },
  }, h('code', text), h('span.copy-word', 'Copy'));
}

const gigabytes = (megabytes) => `${megabytes / 1024} GB`;

function size(bytes) {
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  if (bytes < 1024 ** 3) return `${Math.round(bytes / 1024 / 1024)} MB`;
  return `${(bytes / 1024 ** 3).toFixed(1)} GB`;
}

function duration(ms) {
  const minutes = Math.floor(ms / 60_000);
  if (minutes < 1) return 'less than a minute';
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  return hours < 48 ? `${hours} h ${minutes % 60} min` : `${Math.floor(hours / 24)} days`;
}

const when = (time) => new Date(time).toLocaleString(dateLocale(), { dateStyle: 'medium', timeStyle: 'short' });

/* Dates read as in the chosen language; British order for English. */
function dateLocale() {
  const language = app.state?.app.language || 'en';
  return language === 'en' ? 'en-GB' : language.replace('_', '-');
}

/* ---- shared by several pages ---- */

const STATES = { stopped: 'Off', starting: 'Starting', running: 'On', stopping: 'Stopping' };

/** A server that is on but still builds its worlds turns players away, so it is not "On" yet. */
const stateName = ({ state, ready }) => (state === 'running' && ready === false ? 'Getting ready' : STATES[state]);
const stateClass = ({ state, ready }) => (state === 'running' && ready === false ? 'starting' : state);

function head(title, ...actions) {
  return h('header.head', h('h1', title), h('div.row', actions));
}

function powerButtons() {
  const { state, stuck } = app.state.server;
  if (state === 'stopped') return [h('button.primary.big', { id: 'start', disabled: Boolean(app.state.busy), onclick: (event) => startServer(event) }, 'Start')];
  if (state === 'running') {
    return [
      h('button.big', { id: 'restart', onclick: (event) => act(event, () => call('restart')) }, 'Restart'),
      h('button.big', { id: 'stop', onclick: (event) => act(event, () => call('stop')) }, 'Stop'),
    ];
  }
  if (stuck) {
    return [h('button.danger.big', {
      onclick: async (event) => {
        if (await confirmFirst({ title: 'End the server by force?', text: 'It has not stopped by itself. Whatever was built in the last minutes may be lost.', yes: 'End it', danger: true })) act(event, () => call('kill'));
      },
    }, 'Force stop')];
  }
  return state === 'starting' ? [h('button.big', { onclick: (event) => act(event, () => call('stop')) }, 'Cancel')] : [];
}

/**
 * Start, but first: when the port is taken, offer to stop the server that has it or to move this one.
 * Without the offer, the second server would only fail with a message.
 */
async function startServer(event, takeOver = false) {
  const button = { currentTarget: event.currentTarget };
  const clash = await act(button, () => call('portClash'));
  if (clash === undefined) return;
  if (clash) {
    const who = clash.other ? `${clash.other} is on and uses` : 'Another program on this computer uses';
    const choice = await askWhich({
      title: 'This port is taken',
      text: `${who} port ${clash.port}. Two servers can't share one. You can ${clash.other ? `stop ${clash.other}, or ` : ''}give this server port ${clash.free}. Its address then ends in :${clash.free}.`,
      choices: [clash.other && ['stop', `Stop ${clash.other}`], ['move', `Use port ${clash.free}`]].filter(Boolean),
    });
    if (!choice) return;
    const done = await act(button, async () => {
      if (choice === 'stop') await call('stopServer', clash.id);
      else await call('saveSettings', { 'server-port': String(clash.free) });
      return true;
    });
    if (!done) return;
  }
  await act(button, () => call('start', takeOver));
}

/** A question with more than one way to say yes; resolves null when cancelled. The last choice is the main one. */
function askWhich({ title, text, choices }) {
  const dialog = $('dialog');
  return new Promise((resolve) => {
    dialog.replaceChildren(
      h('h2', title),
      h('p', text),
      h('div.row.end',
        h('button', { onclick: () => dialog.close('') }, 'Cancel'),
        choices.map(([value, label], i) => h(i === choices.length - 1 ? 'button.primary' : 'button', { id: `choice-${value}`, onclick: () => dialog.close(value) }, label))),
    );
    dialog.returnValue = '';
    dialog.onclose = () => resolve(dialog.returnValue || null);
    dialog.showModal();
  });
}

/** Plain survival comes in three kinds; the last two are switches of Cubora. */
const SURVIVAL_TYPES = [['normal', 'Normal', 'Survival as you know it.'], ['lifesteal', 'Lifesteal', 'Every kill takes a heart.'], ['hardcore', 'Hardcore', 'Three lives, then you only watch.']];

function survivalTypes(name, value, onchange) {
  return h('div.field', h('span.label', 'What kind of survival?'),
    h('div.types', { role: 'radiogroup', 'aria-label': 'What kind of survival?' }, SURVIVAL_TYPES.map(([id, title, text]) => h('button.card', {
      type: 'button', id: `${name}-${id}`, role: 'radio', 'aria-checked': String(value === id), onclick: () => value !== id && onchange(id),
    }, h('strong', title), h('span.help', text)))),
    h('span.help', 'You can change this later.'));
}

/* The same words in the setup and under Server settings. */
const MICROSOFT_HELP = 'Switch this off to let people without a Microsoft account join too. The risk: Minecraft then no longer checks who is who, so anyone can join under your name or a friend’s.';

const allOnOff = (name, set) => h('div.row.end', h('button.small', { type: 'button', id: `${name}-all-on`, onclick: () => set(true) }, 'All on'),
  h('button.small', { type: 'button', id: `${name}-all-off`, onclick: () => set(false) }, 'All off'));

/** What the measurements suggest for this many players at once. */
function memoryFor(players) {
  return app.state.memory.table.find((row) => row.players === null || (Number(players) || 1) <= row.players);
}

/**
 * The slider for the memory, what this computer can spare, what is recommended and about how many can play with it.
 * `software` says what runs the server, for the details.
 */
function memoryField(value, change, players, { version = app.state.paper?.version, java = app.state.paper?.java } = {}) {
  const { memory } = app.state;
  const { total, system, server } = memory.share;
  const row = memoryFor(players);
  const many = row.players === null ? 'more than 20 players' : `up to ${row.players} players at once`;
  const about = (mb) => `With ${gigabytes(mb)}, about ${memory.estimates.find(([from]) => mb >= from)[1]} players can play at once. A rough guess.`;
  const output = h('output', gigabytes(value));
  const estimate = h('span', { id: 'memory-estimate' }, about(value));
  const tooMuch = h('p.hint.warn', { id: 'memory-warning', hidden: value <= server * 1024 }, 'That leaves little for the rest of the computer, which may get slow.');
  const slider = h('input', { id: 'memory', type: 'range', min: memory.min, max: memory.max, step: 512, value,
    oninput: (e) => {
      const mb = Number(e.target.value);
      change(mb);
      output.textContent = t(gigabytes(mb));
      estimate.textContent = t(about(mb));
      tooMuch.hidden = mb <= server * 1024;
    } });
  const who = app.state.platform === 'win32' ? 'Windows' : 'Your computer';
  return h('div.field.memory', h('span.label', 'Memory for the server'),
    h('span.help', `This computer has ${total} GB. ${who} and Minecraft need about ${system} GB, and a little should stay free, so up to ${server} GB can go to the server.`),
    h('div.row', slider, output),
    h('span.help', estimate, ' ', `Recommended: ${gigabytes(row.mb)} for ${many}.`),
    tooMuch,
    h('details.fold', { open: Boolean(app.values.memoryDetails), ontoggle: (event) => { app.values.memoryDetails = event.currentTarget.open; } }, h('summary', 'Details'),
      h('div.facts',
        h('span.help', 'Server software'), h('code', version ? `Paper, Minecraft ${version}` : 'Paper'),
        h('span.help', 'Java'), h('code', java ? `Java ${java} or newer` : 'Chosen to fit this version'),
        h('span.help', 'Recommended memory'), h('code', memory.table.map((one) => `${one.players === null ? 'more' : `up to ${one.players}`}: ${gigabytes(one.mb)}`).join(', '))),
      h('p.help', 'More memory than that does not make a small server faster.')));
}
