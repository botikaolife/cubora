'use strict';

/** The small desktop widget: what it shows. */

const fs = require('node:fs');
const path = require('node:path');
const properties = require('./properties');
const { lanAddresses } = require('./game-server');

const FOLDER = 'cubora-widget';

/** The server the widget is about: the open one if it is on, else another that is on, else the open or first one. */
function choose(launcher) {
  const on = (server) => server && server.server.state !== 'stopped';
  if (on(launcher.opened)) return launcher.opened;
  const all = launcher.installed();
  return all.find(on) || launcher.opened || all[0] || null;
}

/** What the widget shows. Nothing secret is in here. */
async function status(launcher) {
  const server = choose(launcher);
  if (!server) return { name: null, state: 'stopped', players: [], max: null, memory: null, allowed: null, tps: null, address: null, bedrock: null };
  const { state } = server.server;
  const port = server.port();
  const host = lanAddresses()[0] || 'localhost';
  const { online, tunnel, bedrockTunnel } = server.store.data;
  const phones = server.bedrock();
  // The address that works from anywhere, and until there is one, the one for the same Wi-Fi.
  const forPhones = (online && phones.online && bedrockTunnel?.address) || host;
  // A server that is just stopping answers no more; the widget then shows less.
  const now = state === 'running' ? await server.stats().catch(() => null) : null;
  return {
    name: server.store.data.name,
    state,
    players: [...server.server.players.values()].map((player) => player.name),
    max: Number(properties.read(server.file('server.properties'))['max-players']) || null,
    memory: now?.memory ?? null,
    allowed: server.store.data.memoryMb * 1024 * 1024 || null,
    tps: now?.tps ?? null,
    address: (online && tunnel?.address) || (port === 25565 ? host : `${host}:${port}`),
    bedrock: phones.on ? { address: forPhones, port: phones.port } : null,
  };
}

/** 1.0.0-beta.2 could add widget wallpapers to Wallpaper Engine and Lively. Takes such a folder away, and nothing else. */
function removeWallpaper(folder) {
  if (folder && path.basename(folder) === FOLDER) fs.rmSync(folder, { recursive: true, force: true });
}

module.exports = { removeWallpaper, status };
