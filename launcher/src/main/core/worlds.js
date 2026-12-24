'use strict';

/**
 * Cubora's worlds. "worlds json" in the console answers with one line about all of them and one line for each; every
 * other "worlds" command ends with one line that starts with "Cubora worlds done:" or "Cubora worlds failed:".
 */

const { UserError } = require('./net');

const LIST = 'Cubora worlds: ';
const ONE = 'Cubora world: ';
const ANSWER = /^Cubora worlds (done|failed): (.*)$/;

/**
 * What the setup offers. The survival world is always there. "features" are not worlds but switches of the whole server;
 * a running Cubora says itself which kinds it can make.
 */
const KINDS = [
  { id: 'skyblock', name: 'Skyblock', text: 'A small island in the sky that you make grow. Everyone together at first; on the Worlds page you can give each their own.', many: false },
  { id: 'lifesteal', name: 'Lifesteal', text: 'Every kill takes a heart. Lose the last one and you are out.', many: true, clashes: ['hardcore'] },
  { id: 'creative', name: 'Creative', text: 'Unlimited blocks on flat land, for building together.', many: true },
  { id: 'plots', name: 'Creative plots', text: 'Unlimited blocks, and everyone has a plot of their own.', many: false },
  { id: 'hardcore', name: 'Hardcore', text: 'Three lives. After that you can only watch.', many: true, clashes: ['lifesteal'] },
  { id: 'fun', name: 'Fun', text: 'Survival with a funny twist that changes: ten times smaller, random drops, a floor of lava...', many: true },
  { id: 'manhunt', name: 'Manhunt', text: 'One runs and tries to kill the dragon, the others hunt. Every round has a new map.', many: false },
  { id: 'survival', name: 'Another survival', text: 'One more normal world, for another group.', many: true },
];

/** The first world of a server has the id "survival", and the lobby its own. */
const RESERVED = ['survival', 'lobby'];

const isListLine = (text) => text.startsWith(LIST) || text.startsWith(ONE);
const isAnswer = (text) => ANSWER.test(text);

function answer(line) {
  const [, result, text] = ANSWER.exec(line);
  return { ok: result === 'done', text };
}

/** Null when the answer is not complete, so that half a list never replaces a whole one. */
function parse(lines) {
  try {
    const all = lines.filter((line) => line.startsWith(LIST)).map((line) => JSON.parse(line.slice(LIST.length))).at(-1);
    const list = lines.filter((line) => line.startsWith(ONE)).map((line) => JSON.parse(line.slice(ONE.length)));
    if (!all || all.version !== 1 || list.length !== all.count) return null;
    return { lobby: all.lobby, ownLobby: all.ownLobby === true, kinds: all.kinds, list };
  } catch {
    return null;
  }
}

const find = (known, id) => known?.list.find((one) => one.id === id) || null;

const cleanName = (name) => {
  const text = String(name || '').replace(/[\u0000-\u001f\u007f§]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 32);
  if (!text) throw new UserError('Give the world a name.');
  return text;
};

const toId = (name) => name.normalize('NFKD').toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 24);

function check({ kind, name }) {
  if (!/^[a-z][a-z0-9_-]{0,23}$/.test(kind)) throw new UserError('Unknown kind of world.');
  const text = cleanName(name);
  return { kind, name: text, id: toId(text) || kind };
}

/** The worlds of the setup: known kinds, each name once, nothing that can not be together. */
function checkAll(wanted) {
  const out = [];
  if (!Array.isArray(wanted)) throw new UserError('Unknown kind of world.');
  for (const one of wanted) {
    const kind = KINDS.find((known) => known.id === one?.kind);
    if (!kind) throw new UserError('Unknown kind of world.');
    if (out.some((other) => kind.clashes?.includes(other.kind))) throw new UserError('Lifesteal and Hardcore can not be on one server together.');
    const made = check({ kind: kind.id, name: one.name || kind.name });
    while (RESERVED.includes(made.id) || out.some((other) => other.id === made.id)) made.id = `${made.id.slice(0, 22)}_2`;
    out.push(made);
  }
  return out;
}

/** The console line for a feature or rule of one world. Only what Cubora itself listed gets through. */
function change(known, id, key, value) {
  const one = find(known, id);
  const feature = one?.features.find((each) => each.id === key);
  const rule = one?.rules.find((each) => each.id === key);
  if (!feature && !rule) throw new UserError('Unknown setting.');
  if (feature?.locked) throw new UserError('This does not fit this kind of world.');
  const wanted = typeof value === 'boolean' ? (value ? 'on' : 'off') : String(value);
  const allowed = rule?.type === 'choice' ? rule.options : ['on', 'off'];
  if (!allowed.includes(wanted)) throw new UserError(`Choose one of: ${allowed.join(', ')}.`);
  return { command: `worlds set ${one.id} ${key} ${wanted}`, text: 'Saved.' };
}

/** What a file with a building is called on the server. Only the endings Cubora reads, and nothing the console could misread. */
function buildName(file) {
  const [, name, end] = /([^/\\]*?)\.(schem|nbt|schematic)$/i.exec(String(file)) || [];
  if (end === undefined) throw new UserError('Choose a .schem or .nbt file.');
  return `${name.normalize('NFKD').replace(/[^A-Za-z0-9_-]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40) || 'build'}.${end.toLowerCase()}`;
}

/** A Minecraft command for this world instead of the main one. */
const inside = (one, command) => `execute in ${one.key} run ${command}`;

module.exports = { KINDS, RESERVED, answer, buildName, change, check, checkAll, cleanName, find, inside, isAnswer, isListLine, parse };
