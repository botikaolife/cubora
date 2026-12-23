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
  for (const [key, value] of Object.entries(props)) {
    if (value === undefined || value === null) continue;
    if (key in element && key !== 'list') element[key] = value;
    else if (value !== false) element.setAttribute(key, value === true ? '' : value);
  }
  element.append(...children.flat(3).filter((child) => child !== null && child !== undefined && child !== false));
  return element;
}

const call = (action, ...args) => window.minecord.call(action, ...args);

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
    const [key, text] = Array.isArray(one) ? one : [one, one[0].toUpperCase() + one.slice(1)];
    return h('option', { value: key, selected: key === value }, text);
  }));
}

function link(name, text) {
  return h('button.link', { type: 'button', onclick: (event) => act(event, () => call('open', name)) }, text);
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
  }, h('code', text));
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

const when = (time) => new Date(time).toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'short' });
