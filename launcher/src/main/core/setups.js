'use strict';

/**
 * The setup of a server without the server: which features, worlds and settings, so that somebody else can make the
 * same one. As a file, or as a code to paste. It never holds the bot token, players, addresses or anything built.
 */

const zlib = require('node:zlib');
const categories = require('./categories');
const worlds = require('./worlds');
const { UserError } = require('./net');

const FORMAT = 1;
const PREFIX = 'CUBORA1-';
const MAX = 256 * 1024;
const KEY = /^[a-z][a-z0-9_-]*(\.[a-z0-9_-]+)+$/;
const WORLD_KEY = /^[a-z][a-z0-9_-]*$/;
/** From server.properties. The port, the name list switch and the like belong to one computer. */
const SHARED = ['motd', 'max-players', 'difficulty', 'gamemode', 'force-gamemode', 'hardcore', 'pvp', 'allow-flight', 'spawn-protection', 'generate-structures',
  'player-idle-timeout', 'hide-online-players', 'view-distance', 'simulation-distance'];

const value = (raw) => String(raw).replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, 500);

/** @param data the launcher's record of the server, @param properties what server.properties says */
function make(data, properties, plugins = []) {
  const features = new Set((data.features || []).filter((module) => module.status !== 'off' && categories.knows(module.id)).map((module) => module.id));
  const settings = Object.fromEntries((data.features || []).flatMap((module) => module.settings)
    .filter((setting) => setting.value !== setting.fallback && setting.value !== '').map((setting) => [setting.key, setting.value]));
  // The Discord side is on in a new server, so there it matters what is off.
  for (const { id, status } of data.features || []) if (status === 'off' && !categories.knows(id) && id !== 'worlds') settings[`${id}.enabled`] = 'off';
  // What still waits for the next start counts already.
  for (const [key, wanted] of Object.entries(data.pendingSettings)) {
    const id = /^([a-z0-9_-]+)\.enabled$/.exec(key)?.[1];
    if (!id) settings[key] = wanted;
    else if (!categories.knows(id)) settings[key] = wanted;
    else if (wanted === 'on') features.add(id);
    else features.delete(id);
  }
  const known = data.worlds?.list.filter((one) => !one.removed) || [];
  const inside = (one) => ({
    ...Object.fromEntries(one.features.filter((each) => each.server && !each.locked).map((each) => [each.id, each.on ? 'on' : 'off'])),
    ...Object.fromEntries(one.rules.map((rule) => [rule.id, String(rule.value)])),
  });
  const extra = known.filter((one) => !one.main && worlds.KINDS.some((kind) => kind.id === one.kind));
  return {
    cubora: 'setup', format: FORMAT, name: data.name, minecraft: data.paper.version, features: [...features], settings,
    server: Object.fromEntries(SHARED.filter((key) => key in properties).map((key) => [key, properties[key]])),
    main: known.filter((one) => one.main).map(inside)[0] || {},
    worlds: [...extra.map((one) => ({ kind: one.kind, name: one.name, set: inside(one) })), ...data.pendingWorlds.map(({ kind, name }) => ({ kind, name, set: {} }))],
    games: Boolean(data.pendingGames || (features.has('arenas') && known.length)),
    plugins,
  };
}

/** Takes only what belongs in a setup. It comes from someone else. */
function check(raw) {
  if (raw?.cubora !== 'setup') throw new UserError('This is not a Cubora setup.');
  if (raw.format > FORMAT) throw new UserError('This setup was made with a newer launcher. Update yours first.');
  if (!/^\d+(\.\d+)+$/.test(raw.minecraft)) throw new UserError('This setup is damaged.');
  const list = (all) => (Array.isArray(all) ? all.slice(0, 200) : []);
  const pairs = (all, key) => Object.fromEntries(Object.entries(all && typeof all === 'object' ? all : {}).slice(0, 1000)
    .filter(([name, one]) => key.test(name) && ['string', 'number', 'boolean'].includes(typeof one)).map(([name, one]) => [name, value(one)]));
  const wanted = list(raw.worlds);
  const made = worlds.checkAll(wanted.map((one) => ({ kind: one?.kind, name: one?.name })));
  return {
    cubora: 'setup', format: FORMAT, name: value(raw.name).slice(0, 60) || 'Minecraft server', minecraft: raw.minecraft,
    features: list(raw.features).filter((id) => typeof id === 'string' && WORLD_KEY.test(id)),
    settings: pairs(raw.settings, KEY),
    server: Object.fromEntries(Object.entries(pairs(raw.server, /^[a-z-]+$/)).filter(([key]) => SHARED.includes(key))),
    main: pairs(raw.main, WORLD_KEY),
    worlds: made.map((one, i) => ({ ...one, set: pairs(wanted[i].set, WORLD_KEY) })),
    games: raw.games === true,
    plugins: list(raw.plugins).map(value).filter(Boolean),
  };
}

/** What a checked setup leaves to do for the first start. */
function toPending(setup) {
  return {
    pendingSettings: { ...Object.fromEntries(categories.withNeeds(setup.features).map((id) => [`${id}.enabled`, 'on'])), ...setup.settings },
    pendingWorlds: setup.worlds.map(({ kind, id, name }) => ({ kind, id, name })),
    pendingInWorlds: [{ id: 'survival', set: setup.main }, ...setup.worlds.map(({ id, set }) => ({ id, set }))].filter((one) => Object.keys(one.set).length),
    pendingGames: setup.games,
  };
}

const toCode = (setup) => PREFIX + zlib.deflateRawSync(JSON.stringify(setup), { level: 9 }).toString('base64url');

/** Reads a code or the content of a file. */
function read(text) {
  const plain = String(text).trim();
  let raw;
  try {
    // A chat may have broken the code into lines.
    raw = JSON.parse(plain.startsWith(PREFIX) ? zlib.inflateRawSync(Buffer.from(plain.slice(PREFIX.length).replace(/\s+/g, ''), 'base64url'), { maxOutputLength: MAX }).toString() : plain);
  } catch (error) {
    throw new UserError(`This is not a complete Cubora setup. A code starts with ${PREFIX} and has to be copied to its last letter.`, { cause: error });
  }
  return check(raw);
}

module.exports = { MAX, check, make, read, toCode, toPending };
