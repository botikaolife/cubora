'use strict';

/**
 * Understands the console's answer to "/settings list", in which Cubora describes every module and setting itself.
 * That way the launcher shows exactly what the installed Cubora can do, whatever its version.
 */

const HEADER = 'Cubora settings';
const OLD_HEADER = 'Minecord settings'; // a plugin from before the rename
const MODULE = /^(.+?) \(([a-z][a-z0-9_-]*)\): (on|off|failed to start|waiting to start|not available right now) \[(set in-game|from config\.yml|default)\] - (.*)$/;
const SETTING = /^ {2}([a-z][a-z0-9_.-]*) = (.*) \[(set in-game|from config\.yml|default); default (.*); (on or off|-?\d+ to -?\d+|up to \d+ characters)\] - (.*)$/;
const NOTE = /^ {2}(Not running|Needs|Works better with|Needed by|Cannot run together with|Commands): (.*)$/;

const isListLine = (text) => text === HEADER || text === OLD_HEADER || MODULE.test(text) || SETTING.test(text) || NOTE.test(text);

const empty = (text) => (text === '(empty)' ? '' : text);

function parse(lines) {
  const modules = [];
  let current = null;
  for (const line of lines) {
    let match = MODULE.exec(line);
    if (match) {
      current = { id: match[2], name: match[1], status: match[3], description: match[5], notes: [], settings: [] };
      modules.push(current);
      continue;
    }
    if (!current) continue;
    match = SETTING.exec(line);
    if (match) {
      const setting = { key: match[1], value: match[2], fallback: match[4], description: match[6] };
      const range = /^(-?\d+) to (-?\d+)$/.exec(match[5]);
      if (match[5] === 'on or off') setting.type = 'switch';
      else if (range) Object.assign(setting, { type: 'number', min: Number(range[1]), max: Number(range[2]) });
      else Object.assign(setting, { type: 'text', max: Number(/\d+/.exec(match[5])[0]), value: empty(setting.value), fallback: empty(setting.fallback) });
      current.settings.push(setting);
      continue;
    }
    match = NOTE.exec(line);
    if (match) current.notes.push({ label: match[1], text: match[2] });
  }
  return modules;
}

/** Puts freshly read modules over the ones known before. */
function merge(known, fresh) {
  const byId = new Map(fresh.map((module) => [module.id, module]));
  const merged = (known || []).map((module) => byId.get(module.id) || module);
  const ids = new Set(merged.map((module) => module.id));
  return merged.concat(fresh.filter((module) => !ids.has(module.id)));
}

function find(modules, key) {
  for (const module of modules || []) {
    if (key === `${module.id}.enabled`) return { module, type: 'switch', key };
    const setting = module.settings.find((one) => one.key === key);
    if (setting) return { module, setting, type: setting.type, key };
  }
  return null;
}

/** The value as Cubora takes it, or an error text. */
function check(target, raw) {
  if (target.type === 'switch') return { value: raw === true || raw === 'on' ? 'on' : 'off' };
  const { setting } = target;
  if (target.type === 'number') {
    const number = Number(raw);
    if (!Number.isInteger(number) || number < setting.min || number > setting.max) {
      return { error: `Enter a whole number from ${setting.min} to ${setting.max}.` };
    }
    return { value: String(number) };
  }
  const text = String(raw).replace(/[\u0000-\u001f\u007f]/g, ' ').trim();
  if (text.length > setting.max) return { error: `Use at most ${setting.max} characters.` };
  return { value: text };
}

module.exports = { HEADER, check, find, isListLine, merge, parse };
