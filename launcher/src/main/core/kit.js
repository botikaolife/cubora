'use strict';

/*
 * The starter kit of Cubora. "kit json" in the console answers with one line about it; "kit json <change>" answers with
 * one line that starts with "Cubora kit done:" or "Cubora kit failed:".
 */

const { UserError } = require('./net');

const STATE = 'Cubora kit: ';
const ANSWER = /^Cubora kit (done|failed): (.*)$/;

const isState = (text) => text.startsWith(STATE);
const isAnswer = (text) => ANSWER.test(text);

/** Null when the line can not be read. */
function parse(line) {
  try {
    const found = JSON.parse(line.slice(STATE.length));
    return found.version === 1 && Array.isArray(found.items) ? { firstJoin: found.firstJoin, items: found.items } : null;
  } catch {
    return null;
  }
}

function answer(line) {
  const [, result, text] = ANSWER.exec(line);
  return { ok: result === 'done', text };
}

const item = (name) => {
  const id = String(name || '').trim().toLowerCase().replace(/^minecraft:/, '').replace(/\s+/g, '_');
  if (!/^[a-z0-9_]{1,64}$/.test(id)) throw new UserError('Write the name of an item, such as stone sword.');
  return id;
};

/** The console command for one change. Nothing typed reaches the console unchecked. */
function command(change, value, amount) {
  if (change === 'add') {
    const count = Number(amount);
    if (!Number.isInteger(count) || count < 1 || count > 64) throw new UserError('Choose an amount from 1 to 64.');
    return `kit json add ${item(value)} ${count}`;
  }
  if (change === 'remove') return `kit json remove ${item(value)}`;
  if (change === 'join') return `kit json join ${value === true ? 'on' : 'off'}`;
  if (change === 'copy' && /^\.?[A-Za-z0-9_]{1,16}$/.test(value)) return `kit json copy ${value}`;
  throw new UserError('Unknown change.');
}

module.exports = { isState, isAnswer, parse, answer, command };
