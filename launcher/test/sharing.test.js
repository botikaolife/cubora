'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const yazl = require('yazl');
const archive = require('../src/main/core/archive');
const setups = require('../src/main/core/setups');
const network = require('../src/main/core/net');
const { Drive } = require('../src/main/core/drive');
const { run, TAR } = require('../src/main/core/run');
const { inviteCode } = require('../src/main/core/turns');
const { Launcher } = require('../src/main/core/launcher');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora share '));
const write = (folder, files) => {
  for (const [name, text] of Object.entries(files)) {
    fs.mkdirSync(path.dirname(path.join(folder, name)), { recursive: true });
    fs.writeFileSync(path.join(folder, name), text);
  }
};
const read = (...parts) => fs.readFileSync(path.join(...parts), 'utf8');
const PAPER = { version: '1.21.11', build: 1, jar: 'paper-1.21.11-1.jar' };
const TOKEN = 'secret.bot.token';

/** Someone's launcher with one finished server, or none. The game itself is not needed for passing a world on. */
function person(name, { server = true, google } = {}) {
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x, googleClient: google && { id: 'app' }, openPage: google });
  launcher.notices = [];
  launcher.on('notice', ({ text }) => launcher.notices.push(text));
  if (server) {
    const root = temporary();
    write(path.join(root, 'server'), {
      'server.properties': 'motd=Ours\nlevel-name=world\nserver-ip=10.0.0.5\nrcon.password=hunter2\nenable-rcon=true\n', 'world/level.dat': 'x', 'world/region/r.0.0.mca': 'built once',
      'plugins/cubora.jar': 'jar', 'plugins/Cubora/config.yml': `# bot\ntoken: "${TOKEN}"\nother: 1\n`, 'plugins/Cubora/backups/old.zip': 'big',
      'logs/latest.log': 'log', 'paper-1.21.11-1.jar': 'paper', 'eula.txt': 'eula=true', 'world/session.lock': '',
    });
    launcher.open(launcher.adopt(launcher.store.add({ name: 'Ours', installed: true, root, paper: PAPER, plugin: { version: '1', sha256: '' }, token: 'saved' })).id);
  }
  return launcher;
}

const world = (launcher) => path.join(launcher.current.store.serverDir, 'world', 'region', 'r.0.0.mca');
const quick = (launcher) => { launcher.current.turns.settleMs = 1; return launcher.current; };
const take = (server, options) => server.job('start', (o) => server.turns.begin(o, options));
/** Plays: takes the turn, builds something. */
async function play(launcher, text) {
  await take(quick(launcher));
  fs.writeFileSync(world(launcher), text);
  launcher.current.turns.touch();
  launcher.current.turns.set({ played: true });
}

// The game files are there already in this test, everything else is real.
async function join(launcher, place, me) {
  const root = path.join(temporary(), 'copy');
  const record = launcher.store.add({ name: 'Ours', installed: true, root, paper: PAPER });
  fs.mkdirSync(path.join(root, 'server'), { recursive: true });
  record.set({ shared: { place, me, turn: 0, nonce: null, changed: false } });
  launcher.open(launcher.adopt(record).id);
}

test('a packed server has everything but secrets, downloads and logs', async () => {
  const from = person('A').current.store.serverDir;
  const file = path.join(temporary(), 'server.zip');
  const { sha256, size } = await archive.pack(from, file);
  assert.equal(sha256, crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex'));
  assert.equal(size, fs.statSync(file).size);
  const to = path.join(temporary(), 'inside');
  await archive.unpack(file, to);
  assert.deepEqual(fs.readdirSync(to).sort(), ['plugins', 'server.properties', 'world']);
  assert.equal(read(to, 'world/region/r.0.0.mca'), 'built once');
  assert.ok(!fs.existsSync(path.join(to, 'plugins/Cubora/backups')) && !fs.existsSync(path.join(to, 'world/session.lock')));
  assert.equal(read(to, 'plugins/Cubora/config.yml'), '# bot\ntoken: "YOUR_BOT_TOKEN_HERE"\nother: 1\n');
  assert.equal(read(to, 'server.properties'), 'motd=Ours\nlevel-name=world\nserver-ip=\nrcon.password=\nenable-rcon=false\n');
  assert.ok(read(from, 'plugins/Cubora/config.yml').includes(TOKEN), 'the original keeps it');
});

test('a file from elsewhere is unpacked, found in its folders, and can not reach outside', async () => {
  const zipped = async (add) => {
    const zip = new yazl.ZipFile();
    add(zip);
    zip.end();
    const file = path.join(temporary(), 'x.zip');
    await require('node:stream/promises').pipeline(zip.outputStream, fs.createWriteStream(file));
    return file;
  };
  const link = await zipped((zip) => {
    zip.addBuffer(Buffer.from('/etc'), 'home/container/link', { mode: 0o120777 });
    zip.addBuffer(Buffer.from('motd=Host\n'), 'home/container/server.properties');
  });
  const launcher = person('A', { server: false });
  const found = await launcher.unpackServer(link);
  assert.deepEqual([found.motd, fs.readdirSync(found.from)], ['Host', ['server.properties']]);

  const text = fs.readFileSync(await zipped((zip) => zip.addBuffer(Buffer.from('x'), 'aa/evil.txt'))).toString('latin1').replaceAll('aa/evil.txt', '../evil.txt');
  const evil = path.join(temporary(), 'evil.zip');
  fs.writeFileSync(evil, text, 'latin1');
  await assert.rejects(launcher.unpackServer(evil), /damaged/);
  assert.ok(!fs.existsSync(launcher.incoming), 'nothing is left of it, and the earlier one made room');

  fs.writeFileSync(evil, 'Rar!....');
  await assert.rejects(launcher.unpackServer(evil), /\.zip and \.tar\.gz/);
  const folder = temporary();
  write(folder, { 'backup/server.properties': 'motd=Tar\n' });
  fs.symlinkSync('/etc', path.join(folder, 'backup', 'link'));
  await run(TAR, ['-czf', path.join(folder, 'b.tar.gz'), '-C', folder, 'backup']);
  const tar = await launcher.unpackServer(path.join(folder, 'b.tar.gz'));
  assert.deepEqual([tar.motd, fs.existsSync(path.join(tar.from, 'link', 'hosts'))], ['Tar', false]);
});

test('friends run one server in turns, and only one at a time', async () => {
  const [anna, bela] = [person('A'), person('B', { server: false })];
  const place = { kind: 'folder', folder: temporary() };
  await assert.rejects(bela.inspectShared(place), /no shared server/);
  await anna.current.share(place, 'Anna');
  await assert.rejects(person('C').current.share(place, 'C'), /already a shared server/);
  assert.deepEqual([(await bela.inspectShared(place)).name, (await bela.inspectShared(place)).minecraft], ['Ours', '1.21.11']);
  assert.ok(!read(place.folder, 'cubora-shared.json').includes(TOKEN));

  await play(anna, 'Anna built');
  await join(bela, place, 'Béla');
  await assert.rejects(take(quick(bela)), /Anna is running/);
  await assert.rejects(take(quick(bela), { takeOver: true }), /Anna is running/, 'and is not gone long enough');
  await anna.current.handBack();
  assert.deepEqual([anna.current.store.data.shared.turn, anna.current.store.data.shared.nonce, anna.current.store.data.shared.changed], [2, null, false]);

  await play(bela, 'Béla built');
  assert.equal(anna.current.store.data.shared.nonce, null);
  await bela.current.handBack();
  await take(quick(anna));
  assert.equal(read(world(anna)), 'Béla built');
  assert.equal(read(anna.current.store.serverDir, 'eula.txt').includes('eula=true'), true);
  assert.equal(read(anna.current.store.serverDir, 'plugins/Cubora/backups/old.zip'), 'big', 'what does not travel stays here');
  assert.ok(fs.existsSync(path.join(anna.current.store.serverDir, PAPER.jar)));
  assert.deepEqual(fs.readdirSync(anna.current.store.data.root).sort(), ['backups', 'server']);
  assert.equal(read(anna.current.store.backupDir, 'last-turn/world/region/r.0.0.mca'), 'Anna built', 'what a download replaces is kept until the next one');
  assert.equal(anna.snapshot().backups.length, 0);
  await anna.current.turns.release();
  assert.deepEqual(fs.readdirSync(place.folder).sort(), ['cubora-shared.json', 'world-2.zip', 'world-3.zip']);
  anna.current.turns.leave();
  assert.equal(anna.snapshot().shared, null);
});

test('nobody loses a world when two computers did run it', async () => {
  const [anna, bela] = [person('A'), person('B', { server: false })];
  const place = { kind: 'folder', folder: temporary() };
  await anna.current.share(place, 'Anna');
  await join(bela, place, 'Béla');
  await play(anna, 'Anna built');
  await bela.current.turns.look();
  assert.equal(bela.snapshot().shared.holder.address, null, 'she has none');
  // Her computer goes silent for an hour.
  const file = path.join(place.folder, 'cubora-shared.json');
  const state = JSON.parse(read(file));
  state.holder.seen -= 60 * 60_000;
  fs.writeFileSync(file, JSON.stringify(state));
  await assert.rejects(take(quick(bela)), /Anna is running/, 'only when asked to');
  await take(quick(bela), { takeOver: true });
  await bela.current.turns.finish(() => ({}));

  await anna.current.handBack();
  assert.match(anna.notices.at(-1), /went on with this server/);
  assert.equal(read(world(anna)), 'Anna built');
  await anna.current.turns.look();
  assert.equal(anna.snapshot().shared.conflict, true);
  await assert.rejects(take(quick(anna)), /two versions/, 'nobody decides that for her');
  assert.equal(JSON.parse(read(file)).holder, null, 'and Béla can go on meanwhile');
  await anna.current.useTheirs();
  assert.deepEqual([anna.snapshot().shared.conflict, anna.snapshot().shared.holding], [false, false]);
  await take(quick(anna));
  assert.equal(read(world(anna)), 'built once');
  const aside = fs.readdirSync(anna.current.store.data.root).find((name) => name.includes('before-restore'));
  assert.equal(read(anna.current.store.data.root, aside, 'world/region/r.0.0.mca'), 'Anna built');
  await anna.current.turns.release();

  // Or she decides that hers is the right one.
  fs.writeFileSync(world(anna), 'mine');
  anna.current.turns.touch();
  await anna.current.shareNow();
  await take(quick(bela));
  assert.equal(read(world(bela)), 'mine');
});

test('a world that is not there yet, or a place that is away, stops the start and frees the turn', async () => {
  const [anna, bela] = [person('A'), person('B', { server: false })];
  const place = { kind: 'folder', folder: temporary() };
  await anna.current.share(place, 'Anna');
  await join(bela, place, 'Béla');
  fs.writeFileSync(path.join(place.folder, 'world-1.zip'), 'half');
  await assert.rejects(take(quick(bela)), /has not arrived/);
  assert.equal(JSON.parse(read(place.folder, 'cubora-shared.json')).holder, null);
  assert.equal(bela.current.store.data.shared.nonce, null);
  // Two start at the same moment: the one who wrote last goes on.
  const first = quick(anna).turns;
  first.settleMs = 200;
  const starting = take(anna.current);
  setTimeout(() => {
    const state = JSON.parse(read(place.folder, 'cubora-shared.json'));
    fs.writeFileSync(path.join(place.folder, 'cubora-shared.json'), JSON.stringify({ ...state, holder: { name: 'Béla', nonce: 'other', since: 1, seen: Date.now() } }));
  }, 60);
  await assert.rejects(starting, /same moment/);
  fs.rmSync(place.folder, { recursive: true });
  await assert.rejects(take(anna.current), /is not there/);
});

const MODULES = [
  { id: 'economy', status: 'on', settings: [{ key: 'economy.start', value: '500', fallback: '100' }, { key: 'economy.max', value: '9', fallback: '9' }] },
  { id: 'homes', status: 'off', settings: [] }, { id: 'warps', status: 'on', settings: [] }, { id: 'worlds', status: 'on', settings: [] },
  { id: 'leveling', status: 'off', settings: [] }, { id: 'tickets', status: 'not available right now', settings: [] },
];
const WORLDS = { lobby: 'ready', kinds: [], list: [
  { id: 'survival', kind: 'survival', main: true, name: 'Survival', features: [], rules: [{ id: 'pvp', value: 'off' }] },
  { id: 'lobby', kind: 'lobby', name: 'Lobby', features: [], rules: [] },
  { id: 'sky', kind: 'skyblock', name: 'Ég', features: [{ id: 'economy', on: false, server: true }, { id: 'islands', on: true, server: true, locked: true }], rules: [] },
] };

test('a setup travels as a code: features, worlds and settings, no people and no secrets', () => {
  const launcher = person('A');
  const server = launcher.current;
  server.store.set({ features: MODULES, worlds: WORLDS, pendingSettings: { 'homes.enabled': 'on', 'warps.enabled': 'off' }, pendingWorlds: [{ kind: 'creative', id: 'creative', name: 'Creative' }] });
  server.player('op', 'Alma');
  const code = setups.toCode(server.setup());
  assert.match(code, /^CUBORA1-[\w-]+$/);
  const setup = launcher.readSetup(` ${code.slice(0, 50)}\n${code.slice(50)} `);
  assert.deepEqual(setup, launcher.readSetup(JSON.stringify(server.setup())), 'the file says the same');
  for (const secret of ['saved', TOKEN, 'Alma', 'hunter2', '10.0.0.5', server.store.data.root]) assert.ok(!JSON.stringify(setup).includes(secret), secret);
  assert.deepEqual([setup.features, setup.settings, setup.server, setup.main], [['economy', 'homes'], { 'economy.start': '500', 'leveling.enabled': 'off' }, { motd: 'Ours' }, { pvp: 'off' }]);

  const plan = server.plan({ root: temporary(), version: '1.21.11', name: 'New', maxPlayers: 5, difficulty: 'easy', whitelist: true, memoryMb: 2048, eula: true, setup });
  assert.deepEqual(plan.pendingWorlds.map(({ kind, name }) => [kind, name]), [['skyblock', 'Ég'], ['creative', 'Creative']]);
  assert.deepEqual(plan.pendingInWorlds, [{ id: 'survival', set: { pvp: 'off' } }, { id: plan.pendingWorlds[0].id, set: { economy: 'off' } }]);
  assert.deepEqual([plan.pendingSettings['homes.enabled'], plan.pendingSettings['economy.start'], plan.settings.motd], ['on', '500', 'New']);
});

test('a setup from a stranger can not carry anything else', () => {
  const launcher = person('A', { server: false });
  const base = { cubora: 'setup', format: 1, name: 'x', minecraft: '1.21.11' };
  const setup = launcher.readSetup(JSON.stringify({ ...base, settings: { 'a.b': 'x\nop Eve', 'bad key\n': '1', constructor: '1' }, server: { 'server-port': '1', 'resource-pack': 'http://x', difficulty: 'easy' }, features: ['homes', 'x\ny', 5] }));
  assert.deepEqual([setup.settings, setup.server, setup.features], [{ 'a.b': 'x op Eve' }, { difficulty: 'easy' }, ['homes']]);
  assert.throws(() => launcher.readSetup('CUBORA1-xyz'), /complete/);
  assert.throws(() => launcher.readSetup('{}'), /not a Cubora setup/);
  assert.throws(() => launcher.readSetup(JSON.stringify({ ...base, format: 2 })), /newer launcher/);
});

/** Stands in for Google: sign-in page, tokens, and a Drive where each account sees only files it made or picked. */
function fakeGoogle() {
  const files = new Map();
  const seen = new Map([['anna', new Set()], ['bela', new Set()]]);
  const log = { invited: [], flaky: 1, chunks: 0, lastRevision: 0 };
  const json = (value, status = 200, headers = {}) => new Response(value === null ? null : JSON.stringify(value), { status, headers });
  const sessions = new Map();
  network.useFetch(async (address, options = {}) => {
    const url = new URL(address);
    const { method = 'GET', body } = options;
    if (url.host === 'oauth2.googleapis.com') {
      const values = new URLSearchParams(body);
      const user = (values.get('code') || values.get('refresh_token')).split(':')[1];
      return json({ access_token: user, refresh_token: `r:${user}`, expires_in: 3600 });
    }
    const user = options.headers.Authorization.replace('Bearer ', '');
    const mine = seen.get(user);
    if (url.pathname.endsWith('/about')) return json({ user: { emailAddress: `${user}@example.com`, displayName: user } });
    if (url.pathname === '/drive/v3/files') {
      const id = `file_id_${files.size}xxxx`;
      files.set(id, { ...JSON.parse(body), revisions: new Map() });
      mine.add(id);
      return json({ id });
    }
    const [, id, rest = '', revision] = /\/files\/([\w-]+)(\/\w+)?(?:\/([\w-]+))?/.exec(url.pathname);
    if (!mine.has(id)) return json({ error: { errors: [{ reason: 'notFound' }] } }, 404);
    const file = files.get(id);
    if (rest === '/permissions') { log.invited.push([JSON.parse(body), url.searchParams.get('emailMessage')]); return json({}); }
    if (rest === '/revisions') {
      if (!revision) return json({ revisions: [...file.revisions.keys()].map((one) => ({ id: one, modifiedTime: new Date(Number(one.slice(3)) * 1000).toISOString() })) });
      if (method === 'DELETE') { file.revisions.delete(revision); return json(null, 204); }
      return new Response(file.revisions.get(revision));
    }
    if (url.searchParams.get('session')) {
      const total = sessions.get(id);
      const range = options.headers['Content-Range'];
      if (!range.startsWith('bytes */')) {
        if (log.flaky-- > 0) throw new Error('connection lost');
        total.push(body);
        log.chunks++;
      }
      const have = Buffer.concat(total);
      if (have.length < Number(range.split('/')[1])) return json(null, 308, have.length ? { range: `bytes=0-${have.length - 1}` } : {});
      const headRevisionId = `rev${++log.lastRevision}`;
      file.revisions.set(headRevisionId, have);
      if (log.breakNext) { log.breakNext = false; return json({ headRevisionId, sha256Checksum: 'f'.repeat(64) }); }
      return json({ headRevisionId, sha256Checksum: crypto.createHash('sha256').update(have).digest('hex') });
    }
    if (url.searchParams.get('uploadType') === 'resumable') { sessions.set(id, []); return json({}, 200, { location: `${url.origin}/files/${id}?session=1` }); }
    if (log.expired) { log.expired = false; return json({}, 401); }
    if (log.busy) { log.busy--; return json({}, 503); }
    if (method === 'PATCH') Object.assign(file, JSON.parse(body));
    if (method === 'PATCH' && log.loseAnswer) { log.loseAnswer = false; throw new Error('connection lost'); }
    if (method === 'DELETE') { files.delete(id); return json(null, 204); }
    return json({ description: file.description, trashed: false });
  });
  const invitedTo = (user) => [...files.keys()].filter(() => log.invited.some(([{ emailAddress }]) => emailAddress === `${user}@example.com`));
  /** What the user does in the browser: signs in, and picks the first server shown. */
  const browser = (user) => (address) => {
    const query = new URL(address).searchParams;
    assert.equal(query.get('scope'), 'https://www.googleapis.com/auth/drive.file');
    const shown = invitedTo(user).filter((id) => (query.get('file_ids') ? query.get('file_ids') === id : files.get(id).mimeType === query.get('mimetypes')));
    const picked = query.get('trigger_onepick') ? shown.slice(0, 1) : [];
    picked.forEach((id) => seen.get(user).add(id));
    fetch(`${query.get('redirect_uri')}/?${new URLSearchParams({ state: query.get('state'), code: `c:${user}`, picked_file_ids: picked.join(',') })}`);
  };
  return { log, browser, files };
}

test('on Google Drive an email address is all it takes for a friend to go on with the world', async () => {
  const google = fakeGoogle();
  const anna = person('A', { google: google.browser('anna') });
  let account = 'bela';
  const bela = person('B', { server: false, google: (url) => google.browser(account)(url) });
  await assert.rejects(anna.shareWith('not an address'), /email/);
  assert.equal(anna.snapshot().google.account, null, 'and nothing was asked or made for it');
  await assert.rejects(bela.joinOnGoogle(), /No server was chosen/);

  // Larger than one piece of an upload, and nothing a zip could make small.
  fs.writeFileSync(path.join(anna.current.store.serverDir, 'world', 'big.gz'), crypto.randomBytes(17 * 1024 * 1024));
  await anna.shareWith(' bela@example.com ');
  assert.ok(google.log.chunks > 2);
  assert.equal(anna.snapshot().google.account, 'anna@example.com');
  const { code, owner, me } = anna.snapshot().shared;
  assert.deepEqual([owner, me], [true, 'anna']);
  assert.deepEqual(google.log.invited[0][0], { type: 'user', role: 'writer', emailAddress: 'bela@example.com' });
  assert.ok(google.log.invited[0][1].includes(code));
  await anna.shareWith('cecil@example.com');
  assert.equal(google.files.size, 1, 'the second friend gets the same one');

  await assert.rejects(bela.joinOnGoogle('nonsense'), /not an invitation/);
  assert.equal((await bela.joinOnGoogle(code)).name, 'Ours');
  const { place, name } = await bela.joinOnGoogle();
  assert.equal(name, 'Ours');
  await join(bela, place, 'Béla');
  bela.current.store.set({ online: true, tunnel: { id: 't', address: 'bela.playit.example:1234' } });
  await play(bela, 'Béla built');
  await assert.rejects(take(quick(anna)), /Béla is running/);
  assert.equal(anna.snapshot().shared.holder.address, 'bela.playit.example:1234', 'so that Anna can join meanwhile');
  await bela.current.handBack();
  await take(quick(anna));
  assert.equal(read(world(anna)), 'Béla built');
  await anna.current.handBack();
  await play(anna, 'more');
  await anna.current.handBack();
  assert.equal([...google.files.values()][0].revisions.size, 2, 'old worlds do not fill the Drive, and the one before stays');

  assert.throws(() => bela.sharedPlace(), /Only the one who shared/);
  await assert.rejects(anna.signOut(), /still needs/);
  account = 'anna';
  await assert.rejects(bela.signIn(), /use bela@example.com/);
  assert.equal(bela.snapshot().google.account, 'bela@example.com');
  assert.equal(inviteCode(place.file), code);
});

test('a server that could not be sent leaves nothing on Google Drive', async () => {
  const google = fakeGoogle();
  const anna = person('A', { google: google.browser('anna') });
  anna.current.turns.send = async () => { throw new Error('disk full'); };
  await assert.rejects(anna.shareWith('bela@example.com'), /disk full/);
  assert.deepEqual([google.files.size, google.log.invited.length, anna.snapshot().shared], [0, 0, null]);
});

/** Two friends with one server on the stand-in for Google Drive. */
async function sharedPair() {
  const google = fakeGoogle();
  google.log.flaky = 0;
  const anna = person('A', { google: google.browser('anna') });
  const bela = person('B', { server: false, google: google.browser('bela') });
  await anna.shareWith('bela@example.com');
  await join(bela, (await bela.joinOnGoogle()).place, 'Béla');
  quick(anna);
  quick(bela);
  const state = () => JSON.parse([...google.files.values()][0].description);
  return { google, anna, bela, state };
}
const running = (launcher, on = true) => launcher.current.server.setState(on ? 'running' : 'stopped');
/** The parts of a running game that a save needs. */
function pretendGame(launcher) {
  const server = launcher.current;
  const said = [];
  server.afterStart = async () => {};
  server.waitForReady = async () => {};
  server.saveOff = async () => { said.push('off'); };
  server.saveOn = () => { said.push('on'); };
  running(launcher);
  return said;
}

test('a save in the middle of a game gives friends the world, and the turn stays', async () => {
  const { anna, bela, state } = await sharedPair();
  await play(anna, 'first hour');
  const said = pretendGame(anna);
  const { turns } = anna.current;
  turns.maybeSave();
  assert.equal(turns.saving, null, 'not right after the start');
  turns.nextSave = 0;
  turns.maybeSave();
  assert.equal(turns.saving, null, 'nobody played');
  turns.active = true;
  turns.set({ autoSave: false });
  turns.maybeSave();
  assert.equal(turns.saving, null, 'switched off');
  turns.set({ autoSave: true });
  turns.maybeSave();
  assert.ok(anna.snapshot().shared.saving);
  await turns.savingWork;
  assert.deepEqual([state().turn, state().holder.name, anna.snapshot().shared.holding, anna.current.busy], [2, 'anna', true, null]);
  assert.ok(said.indexOf('off') < said.indexOf('on'), 'the game may write again');
  assert.ok(turns.nextSave > Date.now() + 20 * 60_000);
  await assert.rejects(take(bela.current), /anna is running/);

  // Stopped while the next one is on its way: that one ends, and the whole world follows.
  fs.writeFileSync(world(anna), 'second hour');
  const save = turns.saveMeanwhile();
  running(anna, false);
  await save;
  await anna.current.handBack();
  assert.equal(state().holder, null);
  await take(bela.current);
  assert.equal(read(world(bela)), 'second hour');
});

test('a turn that was cut off is given back at the next start of the launcher', async () => {
  const { anna, bela, state } = await sharedPair();
  await play(anna, 'before the power went out');
  anna.current.turns.rest();
  const probe = require('node:net').createServer().listen(0);
  await new Promise((resolve) => { probe.once('listening', resolve); });
  const { port } = probe.address();
  anna.current.writeProperties({ 'server-port': String(port) });
  await anna.recoverShared();
  assert.match(anna.snapshot().shared.problem, /still runs without it/, 'the game may still write its world');
  await assert.rejects(anna.current.shareNow(), /still runs without it/);
  assert.equal(state().turn, 1);
  await new Promise((resolve) => { probe.close(resolve); });
  await anna.recoverShared();
  assert.deepEqual([state().turn, state().holder, anna.snapshot().shared.holding], [2, null, false]);
  await take(bela.current);
  assert.equal(read(world(bela)), 'before the power went out');
});

test('a world that did not arrive whole never takes the place of the last good one', async () => {
  const { google, anna, bela, state } = await sharedPair();
  const before = state().world.ref;
  await play(anna, 'broken on its way');
  google.log.breakNext = true;
  await anna.current.handBack();
  assert.match(anna.notices.at(-1), /not saved for your friends yet.*one piece/);
  assert.equal(state().world.ref, before);
  assert.ok([...google.files.values()][0].revisions.has(before));
  assert.equal(anna.snapshot().shared.holding, true, 'so Béla does not go on with an old world by accident');
  assert.ok(anna.current.retry);
  await anna.current.handBack(1);
  await take(bela.current);
  assert.equal(read(world(bela)), 'broken on its way');
});

test('when only the answer of Google got lost, the world still counts as given back', async () => {
  const { google, anna, state } = await sharedPair();
  await play(anna, 'arrived');
  const write = anna.google.call.bind(anna.google);
  anna.google.call = (url, options) => {
    if (options?.json?.description && !JSON.parse(options.json.description).holder) google.log.loseAnswer = true;
    return write(url, options);
  };
  await anna.current.handBack();
  assert.equal(state().turn, 2);
  assert.equal(anna.snapshot().shared.holding, true);
  await anna.current.handBack(1);
  assert.deepEqual([state().turn, anna.snapshot().shared.holding, anna.snapshot().shared.changed], [2, false, false]);
  assert.ok(!anna.notices.some((text) => /went on with/.test(text)));
});

test('a turn that never got the newest world can not put an old one in its place', async () => {
  const { anna, bela, state } = await sharedPair();
  await play(anna, 'newest');
  await anna.current.handBack();
  const { turns } = bela.current;
  turns.fetch = async () => { throw new Error('connection lost'); };
  const release = turns.release.bind(turns);
  turns.release = async () => {}; // no connection for that either
  await assert.rejects(take(bela.current), /connection lost/);
  turns.release = release;
  assert.equal(bela.snapshot().shared.holding, true);
  await bela.current.handBack();
  assert.deepEqual([state().turn, state().world.by, state().holder], [2, 'anna', null]);
});

test('changed settings alone are no conflict, and a shared place that is gone can be left', async () => {
  const { google, anna, bela } = await sharedPair();
  await take(anna.current);
  await anna.current.handBack();
  await take(bela.current);
  await bela.current.handBack();
  anna.current.writeProperties({ motd: 'New' });
  await anna.current.turns.look();
  assert.deepEqual([anna.snapshot().shared.behind, anna.snapshot().shared.conflict], [true, false]);
  await take(anna.current);
  google.files.clear();
  await assert.rejects(anna.current.shareNow());
  await anna.current.turns.leave();
  assert.equal(anna.snapshot().shared, null);
});

test('a moment of trouble at Google is waited out', async () => {
  const { google, anna } = await sharedPair();
  google.log.expired = true;
  google.log.busy = 1;
  await anna.current.turns.look();
  assert.equal(anna.snapshot().shared.problem, null);
});

/** A connection to Google Drive that only lets some of it through. `behave(sent, log)` says what happens to each piece. */
function slowDrive(behave) {
  let have = Buffer.alloc(0);
  let sessions = 0;
  const log = { pieces: [], asked: 0, sessions: () => sessions };
  const answer = (status, value = {}, headers = {}) => new Response(value && JSON.stringify(value), { status, headers });
  network.useFetch(async (address, { method, headers = {}, body, signal }) => {
    if (address.includes('uploadType=resumable')) { sessions++; have = Buffer.alloc(0); return answer(200, {}, { location: 'https://google.example/session' }); }
    if (address !== 'https://google.example/session') return answer(200, { description: null, revisions: [] });
    assert.equal(method, 'PUT');
    const [, from, total] = /^bytes (?:\*|(\d+)-\d+)\/(\d+)$/.exec(headers['Content-Range']);
    if (from !== undefined) {
      assert.equal(Number(from), have.length, 'goes on where Google is');
      assert.ok(body.length % (256 * 1024) === 0 || have.length + body.length === Number(total));
      log.pieces.push(body.length);
      const arrives = behave(body.length, log);
      if (arrives instanceof Response) return arrives;
      have = Buffer.concat([have, body.subarray(0, arrives)]);
      if (arrives < body.length) await new Promise((_, reject) => { signal.addEventListener('abort', () => reject(signal.reason)); }); // hangs
    } else log.asked++;
    if (have.length < Number(total)) return answer(308, null, have.length ? { range: `bytes=0-${have.length - 1}` } : {});
    return answer(200, { headRevisionId: 'rev', sha256Checksum: crypto.createHash('sha256').update(have).digest('hex') });
  });
  const drive = new Drive('file_id_0xxxx', { account: 'anna', call: (url, { json: _, raw: __, ...options } = {}) => network.request(url, options) });
  Object.assign(drive, { pieceMs: 30, pauseMs: 1 });
  return { drive, log };
}

/** Sends random bytes and resolves with [ref or error, what the progress said]. */
async function sendSome(drive, megabytes, options = {}) {
  const file = path.join(temporary(), 'world.zip');
  const bytes = crypto.randomBytes(megabytes * 1024 * 1024);
  fs.writeFileSync(file, bytes);
  const seen = [];
  const result = await drive.put(file, 1, { sha256: crypto.createHash('sha256').update(bytes).digest('hex'), onProgress: (done, total) => seen.push([done, total]), ...options }).catch((error) => error);
  return [result, seen, bytes.length];
}

test('a world is sent in pieces that show how far it is, larger ones on a fast connection', async () => {
  const { drive, log } = slowDrive((length) => length);
  const [ref, seen, total] = await sendSome(drive, 20);
  assert.equal(ref, 'rev');
  assert.deepEqual(seen[0], [0, total], 'the bar begins at once');
  assert.deepEqual(seen.at(-1), [total, total]);
  assert.ok(seen.every(([done, of], i) => of === total && done <= total && (!i || done >= seen[i - 1][0])), 'never back, never more than there is');
  assert.equal(log.pieces[0], 1024 * 1024);
  assert.ok(log.pieces[1] > log.pieces[0]);
});

test('a connection that keeps hanging still gets the world through, a little at a time', async () => {
  // Never more than 256 KB of a piece arrives before it hangs: large pieces alone would never end.
  const { drive, log } = slowDrive((length) => Math.min(length, 256 * 1024));
  const [ref] = await sendSome(drive, 3);
  assert.equal(ref, 'rev');
  assert.ok(log.asked > 0);
  assert.ok(Math.min(...log.pieces) === 256 * 1024);
});

test('when nothing arrives any more, the upload ends with a reason and does not try for ever', async () => {
  let sent = 0;
  const { drive, log } = slowDrive((length) => (sent++ ? 0 : length));
  const [error, seen] = await sendSome(drive, 3);
  assert.match(error.message, /too slow or keeps breaking off/);
  assert.equal(seen.at(-1)[0], 1024 * 1024);
  assert.ok(log.pieces.length < 15);
});

test('an upload that is cancelled ends at once, and one that Google forgot or slows down goes on', async () => {
  const stop = new AbortController();
  const hanging = slowDrive(() => { setTimeout(() => stop.abort(), 5); return 0; });
  hanging.drive.pieceMs = 60_000;
  assert.equal((await sendSome(hanging.drive, 1, { signal: stop.signal }))[0].message, 'Cancelled.');

  const no = (status, reason) => new Response(JSON.stringify({ error: { errors: [{ reason }] } }), { status });
  const trouble = [no(403, 'userRateLimitExceeded'), no(429), no(503)];
  const { drive, log } = slowDrive((length, { pieces }) => (pieces.length === 3 ? no(410) : pieces.length > 4 && trouble.length ? trouble.pop() : length));
  assert.equal((await sendSome(drive, 12))[0], 'rev');
  assert.deepEqual([log.sessions(), trouble.length], [2, 0]);

  const full = slowDrive(() => no(403, 'storageQuotaExceeded'));
  assert.match((await sendSome(full.drive, 1))[0].message, /is full/);
});
