'use strict';

/**
 * The settings of the bot's Discord servers, which Cubora keeps. "settings discord json" in the console answers with one
 * line about all of them, or about one server; "settings discord set" ends with one line that starts with
 * "Cubora discord done:" or "Cubora discord failed:". docs/SETTINGS.md describes them.
 */

const { UserError } = require('./net');

const ALL = 'Cubora discord: ';
const ONE = 'Cubora discord server: ';
const ANSWER = /^Cubora discord (done|failed): (.*)$/;

const isAll = (text) => text.startsWith(ALL);
const isAnswer = (text) => ANSWER.test(text);
/** Asking for a server that is gone is answered like a change that failed. */
const isOne = (text) => text.startsWith(ONE) || isAnswer(text);

function answer(line) {
  const [, result, text] = ANSWER.exec(line);
  return { ok: result === 'done', text };
}

function read(line, start) {
  try {
    return line?.startsWith(start) ? JSON.parse(line.slice(start.length)) : null;
  } catch {
    return null;
  }
}

function parseAll(line) {
  const all = read(line, ALL);
  return all?.version === 1 ? { connected: all.connected, servers: all.servers } : null;
}

const parseOne = (line) => read(line, ONE);

/** What can be chosen for a setting. Without what the bot could not use. */
function choices(server, option) {
  if (option.type === 'category') return server.categories;
  if (option.type.startsWith('role')) return server.roles.filter((role) => option.use !== 'give' || role.give);
  return server.channels.filter((channel) => option.use === 'any' || channel[option.use]);
}

/** The command for one change. Only what Cubora listed gets through; an empty value is the default. */
function change(server, key, value) {
  const option = server?.groups.flatMap((group) => group.options).find((one) => one.key === key);
  if (!option) throw new UserError('Unknown setting.');
  let text = typeof value === 'boolean' ? (value ? 'on' : 'off') : String(value ?? '');
  // The console takes one line. A new line in a text is written as \n.
  text = text.replace(/\r?\n/g, '\\n').replace(/[\u0000-\u001f\u007f]/g, ' ').trim();
  if (text) {
    if (option.type === 'switch' && !['on', 'off'].includes(text)) throw new UserError('Choose on or off.');
    if (option.type === 'number' && !(/^\d{1,9}$/.test(text) && Number(text) >= option.min && Number(text) <= option.max)) throw new UserError(`Enter a number from ${option.min} to ${option.max}.`);
    if (option.type === 'text' && text.length > option.max) throw new UserError(`Use at most ${option.max} characters.`);
    if (option.type === 'choice' && !option.choices.includes(text)) throw new UserError('Choose one from the list.');
    if (/^(channel|category|role)/.test(option.type)) {
      // One that was chosen before and can't be used any more may stay, so that others can still be taken off.
      const allowed = [...choices(server, option).map((one) => one.id), ...option.value.split(',')];
      if (!text.split(',').every((id) => /^\d+$/.test(id) && allowed.includes(id))) throw new UserError('Choose one from the list.');
    }
  }
  return `settings discord set ${server.id} ${key} ${text}`.trim();
}

module.exports = { isAll, isOne, isAnswer, answer, parseAll, parseOne, change };
