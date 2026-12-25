'use strict';

/**
 * Lets phones, consoles and Windows (Bedrock Edition) join: Geyser translates for them, Floodgate lets them in without
 * a Java account. Since Bedrock 26.60 they connect with NetherNet: on the same Wi-Fi Geyser manages alone, from
 * elsewhere it goes through a "Minecraft Bedrock (NetherNet)" address of playit.gg. Its token is only shown on the
 * website of playit.gg, so the user copies the settings from there once.
 */

const fs = require('node:fs');
const path = require('node:path');
const modrinth = require('./modrinth');
const paper = require('./paper');
const plugins = require('./plugins');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');

const PORT = 19132;
/** Where playit.gg sends the game itself on this computer. Geyser wants another port than its Bedrock one. */
const MEDIA_PORT = 19133;
const NAMES = ['Geyser-Spigot', 'floodgate'];
const CONFIG = path.join('plugins', 'Geyser-Spigot', 'config.yml');
const ENDPOINT = /^https:\/\/([a-z0-9-]+\.)*playit\.gg\/?$/;

// ---- the few lines of YAML that matter ----------------------------------------------------------------

const unquote = (text) => text.trim().replace(/^(["'])(.*)\1$/, '$2');

/** The line of a key like ['bedrock', 'port'], or where it belongs. Knows nothing of lists or multi-line values. */
function locate(lines, keys) {
  let from = 0;
  let to = lines.length;
  let indent = 0;
  for (let depth = 0; depth < keys.length; depth++) {
    const wanted = new RegExp(`^ {${indent}}${keys[depth]}[ \\t]*:(.*)$`);
    let at = from;
    while (at < to && !wanted.test(lines[at])) at++;
    if (at === to) return { found: false, at: to, depth, indent };
    if (depth === keys.length - 1) return { found: true, at, value: wanted.exec(lines[at])[1], indent };
    let end = at + 1;
    let child = 0;
    for (; end < to; end++) {
      if (!lines[end].trim() || lines[end].trimStart().startsWith('#')) continue;
      const spaces = lines[end].length - lines[end].trimStart().length;
      if (spaces <= indent) break;
      child ||= spaces;
    }
    from = at + 1;
    to = end;
    indent = child || indent + 2;
  }
  return null;
}

function get(text, keys) {
  const found = locate(text.split(/\r?\n/), keys);
  return found.found ? unquote(found.value.replace(/\s+#.*$/, '')) : null;
}

/** `value` is written as it is, so quote text before. */
function set(text, keys, value) {
  const lines = text.split(/\r?\n/);
  while (lines.length && !lines.at(-1).trim()) lines.pop();
  const found = locate(lines, keys);
  if (found.found) {
    lines[found.at] = `${' '.repeat(found.indent)}${keys.at(-1)}: ${value}`;
  } else {
    const added = keys.slice(found.depth).map((key, i, rest) => `${' '.repeat(found.indent + i * 2)}${key}:${i === rest.length - 1 ? ` ${value}` : ''}`);
    lines.splice(found.at, 0, ...added);
  }
  return `${lines.join('\n')}\n`;
}

// ---- what is there -------------------------------------------------------------------------------------

function readConfig(serverDir) {
  try {
    return fs.readFileSync(path.join(serverDir, CONFIG), 'utf8');
  } catch (error) {
    if (error.code === 'ENOENT') return '';
    throw error;
  }
}

/** { on, online, port, mediaPort }. `online` means that the settings from playit.gg are in. */
function state(serverDir, minecraft) {
  const installed = plugins.list(path.join(serverDir, 'plugins'), minecraft).filter((one) => one.on).map((one) => one.name);
  const config = readConfig(serverDir);
  return {
    on: NAMES.every((name) => installed.includes(name)),
    online: Boolean(get(config, ['bedrock', 'signaling', 'nxs', 'token'])) && get(config, ['bedrock', 'signaling', 'mode']) === 'nxs',
    port: Number(get(config, ['bedrock', 'port'])) || PORT,
    mediaPort: Number(get(config, ['bedrock', 'webrtc-port'])) || MEDIA_PORT,
  };
}

/** What was copied from playit.gg into this server, for another one that shares the address. */
function online(serverDir) {
  const config = readConfig(serverDir);
  const token = get(config, ['bedrock', 'signaling', 'nxs', 'token']);
  if (!token) return null;
  return { token, endpoint: get(config, ['bedrock', 'signaling', 'nxs', 'endpoint']) || 'https://nethernet.playit.gg', mediaPort: Number(get(config, ['bedrock', 'webrtc-port'])) || MEDIA_PORT };
}

// ---- settings ------------------------------------------------------------------------------------------

/** Takes what counts from the text that playit.gg offers under "Configuration help", and nothing else. */
function parsePasted(text) {
  const lines = String(text).slice(0, 20_000).replace(/\t/g, '  ').split(/\r?\n/);
  const value = (key) => {
    const found = lines.map((line) => new RegExp(`^\\s*${key}\\s*:(.*)$`).exec(line)).find(Boolean);
    return found ? unquote(found[1].replace(/\s+#.*$/, '')) : '';
  };
  const token = value('token');
  const endpoint = value('endpoint') || 'https://nethernet.playit.gg';
  if (!/^[A-Za-z0-9._~+/=:-]{8,4096}$/.test(token)) {
    throw new UserError('This is not the text from playit.gg. There, press Configuration help, choose Geyser, press Copy, and come back here.');
  }
  if (!ENDPOINT.test(endpoint)) throw new UserError('These settings do not come from playit.gg.');
  const port = Number(value('webrtc-port'));
  return { token, endpoint, mediaPort: Number.isInteger(port) && port > 1023 && port < 65536 ? port : MEDIA_PORT };
}

/**
 * Writes Geyser's settings; before its first start too, Geyser fills in the rest. Without `online`, players join on
 * the same Wi-Fi only.
 */
function configure(serverDir, online = null) {
  let text = readConfig(serverDir);
  const put = (keys, value) => { text = set(text, keys, value); };
  put(['bedrock', 'transport'], 'nethernet');
  put(['java', 'auth-type'], 'floodgate');
  put(['bedrock', 'signaling', 'mode'], online ? 'nxs' : 'builtin');
  put(['bedrock', 'signaling', 'stun-discovery'], online ? 'false' : 'true');
  put(['bedrock', 'webrtc-port'], online ? online.mediaPort : 0);
  put(['bedrock', 'signaling', 'nxs', 'token'], `'${online?.token || ''}'`);
  if (online) put(['bedrock', 'signaling', 'nxs', 'endpoint'], online.endpoint);
  const file = path.join(serverDir, CONFIG);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(`${file}.tmp`, text, { mode: 0o600 });
  fs.renameSync(`${file}.tmp`, file);
}

/** The settings without the token, for a copy of the server that leaves this computer. */
function withoutToken(text) {
  if (!get(text, ['bedrock', 'signaling', 'nxs', 'token'])) return null;
  return set(set(set(text, ['bedrock', 'signaling', 'nxs', 'token'], "''"), ['bedrock', 'signaling', 'mode'], 'builtin'), ['bedrock', 'webrtc-port'], 0);
}

// ---- the programs --------------------------------------------------------------------------------------

/** Downloads Geyser, Floodgate and, when Geyser speaks another Minecraft than the server, what bridges that. */
async function fetchAll(minecraft, folder, options) {
  const [geyser] = await getJson(`${sources.modrinth}/project/geyser/version?loaders=${encodeURIComponent('["paper"]')}`);
  const file = geyser?.files.find((one) => one.primary) || geyser?.files[0];
  if (!file) throw new UserError('Geyser can not be downloaded right now. Try again later.');
  const geyserFile = path.join(folder, 'Geyser-Spigot.jar');
  await download(file.url, geyserFile, { sha512: file.hashes.sha512, size: file.size, ...options });

  const floodgate = `${sources.geyser}/floodgate/versions`;
  const latest = await getJson(`${floodgate}/latest/builds/latest`);
  const spigot = latest.downloads?.spigot;
  if (!spigot?.sha256 || !/^[\d.]+(-SNAPSHOT)?$/.test(latest.version) || !Number.isInteger(latest.build)) {
    throw new UserError('Floodgate can not be downloaded right now. Try again later.');
  }
  const floodgateFile = path.join(folder, 'floodgate-spigot.jar');
  await download(`${floodgate}/${latest.version}/builds/${latest.build}/downloads/spigot`, floodgateFile, { sha256: spigot.sha256, ...options });

  const speaks = geyser.game_versions.filter((one) => /^\d+(\.\d+)+$/.test(one)).sort(paper.compareVersions).at(-1);
  const gap = speaks ? paper.compareVersions(minecraft, speaks) : 0;
  const bridges = [];
  for (const id of gap < 0 ? ['viaversion'] : gap > 0 ? ['viaversion', 'viabackwards'] : []) {
    for (const one of await modrinth.fetchPlugin(id, minecraft, folder, options)) if (!bridges.includes(one)) bridges.push(one);
  }
  return [geyserFile, floodgateFile, ...bridges];
}

module.exports = { CONFIG, MEDIA_PORT, NAMES, PORT, configure, fetchAll, get, online, parsePasted, set, state, withoutToken };
