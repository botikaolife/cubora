'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const { GameServer } = require('../src/main/core/game-server');
const { inviteUrl, SMALLER } = require('../src/main/core/discord');
const memory = require('../src/main/core/memory-table');
const net = require('../src/main/core/net');
const ownWorld = require('../src/main/core/own-world');
const paper = require('../src/main/core/paper');

const temp = (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }));
  return folder;
};
const write = (file, text) => {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, text);
};

test('the memory of a computer is split between itself and the server', () => {
  assert.deepEqual(memory.share(16 * 1024 - 300), { total: 16, system: 6, server: 8 });
  assert.equal(memory.share(8 * 1024).server, 2);
  assert.equal(memory.share(4 * 1024).server, 2);
  assert.equal(memory.share(32 * 1024).server, 24);
  assert.equal(memory.players(2048, 8), 10);
  assert.equal(memory.players(3072, 8), 20);
  assert.equal(memory.players(8192, 2), 10, 'a slow processor sets the limit');
});

test('the invitation is a Guild Install, with Administrator or a smaller set', () => {
  const full = new URL(inviteUrl('123456789012345678'));
  assert.equal(full.searchParams.get('scope'), 'bot applications.commands');
  assert.equal(full.searchParams.get('integration_type'), '0');
  const smaller = BigInt(new URL(inviteUrl('123456789012345678', true)).searchParams.get('permissions'));
  assert.equal(smaller, SMALLER);
  assert.equal(smaller & 8n, 0n);
});

/** A world as a single player game or Paper before 26 keeps it, with the Nether beside it. */
function someWorld(folder) {
  const world = path.join(folder, 'Island');
  write(path.join(world, 'level.dat'), 'mine');
  write(path.join(world, 'region', 'r.0.0.mca'), 'overworld');
  write(path.join(world, 'datapacks', 'x.zip'), 'commands');
  write(path.join(world, 'session.lock'), '');
  write(path.join(`${world}_nether`, 'level.dat'), 'nether');
  write(path.join(`${world}_nether`, 'DIM-1', 'region', 'r.0.0.mca'), 'hell');
  return world;
}

test('a world of one’s own is found, copied without data packs and put in place of a made one', async (t) => {
  const folder = temp(t);
  const world = someWorld(path.join(folder, 'zip content'));
  const found = await ownWorld.inspect(path.join(folder, 'zip content'));
  assert.equal(found.folder, world);
  await assert.rejects(ownWorld.inspect(temp(t)), /no Minecraft world/);

  const first = path.join(folder, 'first', 'world');
  await ownWorld.copy(world, first);
  assert.equal(fs.readFileSync(path.join(first, 'DIM-1', 'region', 'r.0.0.mca'), 'utf8'), 'hell');
  assert.ok(!fs.existsSync(path.join(first, 'datapacks')) && !fs.existsSync(path.join(first, 'session.lock')));

  const server = path.join(folder, 'server');
  assert.equal(await ownWorld.swapIn(world, server, 'world', 'home', path.join(server, 'aside')), false, 'not made yet');
  write(path.join(server, 'cubora_home', 'region', 'r.9.9.mca'), 'new land');
  assert.ok(await ownWorld.swapIn(world, server, 'world', 'home', path.join(server, 'aside')));
  assert.equal(fs.readFileSync(path.join(server, 'cubora_home', 'level.dat'), 'utf8'), 'mine');
  assert.ok(!fs.existsSync(path.join(server, 'cubora_home', 'region', 'r.9.9.mca')));
  assert.equal(fs.readFileSync(path.join(server, 'aside', 'cubora_home', 'region', 'r.9.9.mca'), 'utf8'), 'new land');
  assert.equal(fs.readFileSync(path.join(server, 'cubora_home_nether', 'DIM-1', 'region', 'r.0.0.mca'), 'utf8'), 'hell');

  // Minecraft 26 keeps made worlds inside the first one.
  const made = path.join(server, 'world', 'dimensions', 'minecraft', 'cubora_deep');
  write(path.join(made, 'region', 'r.9.9.mca'), 'new land');
  assert.ok(await ownWorld.swapIn(world, server, 'world', 'deep', path.join(server, 'aside')));
  assert.equal(fs.readFileSync(path.join(made, 'region', 'r.0.0.mca'), 'utf8'), 'overworld');
  assert.equal(fs.readFileSync(path.join(`${made}_nether`, 'region', 'r.0.0.mca'), 'utf8'), 'hell');
});

test('the setup passes on who can join, and passwords only without online mode', (t) => {
  const server = new GameServer({ data: {} }, { dataDir: temp(t) });
  const asked = { root: path.join(temp(t), 'S'), version: '1.21.11', name: 'S', memoryMb: 2048, maxPlayers: 5, difficulty: 'easy', whitelist: true, owner: 'Alex', eula: true };
  const open = server.plan({ ...asked, onlineMode: false, passwordLogin: true, bedrock: true });
  assert.equal(open.settings['online-mode'], 'false');
  assert.equal(open.pendingSettings['login.enabled'], 'on');
  assert.equal(open.owner, 'Alex');
  assert.equal(open.bedrock, true);
  assert.deepEqual(open.pendingCommands, ['whitelist add Alex', 'op Alex']);
  const checked = server.plan({ ...asked, onlineMode: true, passwordLogin: true });
  assert.ok(!('online-mode' in checked.settings) && !checked.pendingSettings['login.enabled']);
});

test('Paper is downloaded once for all servers, with what it unpacked', async (t) => {
  const folder = temp(t);
  const jar = Buffer.from('a server');
  let downloads = 0;
  net.useFetch(async (url) => {
    if (url.endsWith('/builds/latest')) {
      return Response.json({ id: 1, downloads: { 'server:default': { name: 'paper-1.jar', url: 'https://example.invalid/paper-1.jar', size: jar.length, checksums: { sha256: crypto.createHash('sha256').update(jar).digest('hex') } } } });
    }
    if (url.endsWith('.jar')) {
      downloads++;
      return new Response(jar);
    }
    return Response.json({ version: { java: { version: { minimum: 21 } } } });
  });
  t.after(() => net.useFetch((...args) => fetch(...args)));
  const cache = path.join(folder, 'cache');
  await paper.installPaper('1.21.11', path.join(folder, 'one'), { cache });
  write(path.join(folder, 'one', 'versions', 'patched.jar'), 'patched');
  await paper.keepPrepared(path.join(folder, 'one'), cache, 'paper-1.jar');
  await paper.installPaper('1.21.11', path.join(folder, 'two'), { cache });
  assert.equal(downloads, 1);
  assert.equal(fs.readFileSync(path.join(folder, 'two', 'versions', 'patched.jar'), 'utf8'), 'patched');
});
