'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const nacl = require('tweetnacl');
const deck = require('../src/main/core/deck');
const { Remote, PROGRAMS, topic } = require('../src/main/core/remote');
const { Launcher } = require('../src/main/core/launcher');
const { ALLOWED, HELPER, PhoneControl, isNear, open, seal } = require('../src/main/core/phone');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-phone-'));
const PAPER = { version: '1.21.11', build: 1 };

// Answers like Paper, and repeats every command so that the test sees it.
const FAKE = `
const say = (text) => console.log('[12:00:00 INFO]: ' + text);
say('Done (1.234s)! For help, type "help"');
require('readline').createInterface({ input: process.stdin }).on('line', (line) => {
  if (line === 'stop') process.exit(0);
  say('<Alma> not an answer'); say('Typed ' + line);
});`;

async function control(actions = {}, remote = {}) {
  const dataDir = temporary();
  const launcher = new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  const server = launcher.adopt(launcher.store.add({ name: 'Test', installed: true, root: temporary(), paper: PAPER }));
  // Below the ports that systems hand out themselves: Windows keeps whole ranges of those for itself.
  launcher.store.data.phone = { on: true, port: 25000 + Math.floor(Math.random() * 7000), phones: [] };
  const phone = new PhoneControl({ launcher, actions, links: { modrinth: 'https://modrinth.com' }, folder: temporary(), protect: (x) => x, reveal: (x) => x, addresses: () => ['127.0.0.1'], remote });
  await phone.start();
  return { launcher, server, phone, url: `http://127.0.0.1:${phone.port}` };
}

const post = (url, body) => fetch(url, { method: 'POST', body: typeof body === 'string' ? body : JSON.stringify(body) });

/** What the phone's page does, see src/phone/link.js. */
async function pair({ phone, url }) {
  phone.pair();
  const { secret } = phone.pairing;
  const key = nacl.randomBytes(32);
  const body = { box: seal({ key: Buffer.from(key).toString('base64'), name: 'Test <b>phone' }, secret) };
  const { id } = open(await (await post(`${url}/pair`, body)).text(), key);
  let last = Date.now() * 1000;
  const pack = (message) => ({ id, box: seal({ number: ++last, ...message }, key) });
  const ask = async (action, server, ...args) => open(await (await post(`${url}/do`, pack({ action, server, args }))).text(), key);
  return { id, key, body, ask, pack };
}

test('only a phone with the code gets in, once, and nothing works twice', async () => {
  const done = [];
  const all = await control({ start: (server, ...args) => { done.push([server.store.data.name, ...args]); }, connectBot: () => done.push('token') });
  const { phone, url, server } = all;
  try {
    assert.equal((await post(`${url}/pair`, { box: seal({ key: 'x' }, nacl.randomBytes(32)) })).status, 403, 'no code is shown');
    const mine = await pair(all);
    assert.equal(phone.info().phones[0].name, 'Test bphone');
    assert.equal(phone.info().phones[0].key, undefined);
    assert.equal((await post(`${url}/pair`, mine.body)).status, 403, 'the code is used up');

    const message = mine.pack({ action: 'start', server: server.id, args: [true] });
    assert.equal(open(await (await post(`${url}/do`, message)).text(), mine.key).ok, true);
    const again = open(await (await post(`${url}/do`, message)).text(), mine.key);
    assert.equal(typeof again.now, 'number');
    assert.deepEqual(done, [['Test', true]], 'a recorded message does nothing');

    for (const number of [(Date.now() - 3_600_000) * 1000, (Date.now() + 3_600_000) * 1000, 'x', null]) {
      const old = await post(`${url}/do`, { id: mine.id, box: seal({ number, action: 'start', server: server.id }, mine.key) });
      assert.equal(open(await old.text(), mine.key).ok, undefined);
    }
    assert.match((await mine.ask('connectBot', server.id, 'x')).error, /only works on the computer/);
    assert.match((await mine.ask('constructor', server.id)).error, /only works on the computer/);
    assert.match((await mine.ask('start', 'other')).error, /not in the launcher/);
    assert.equal((await mine.ask('link', null, 'modrinth')).value, 'https://modrinth.com');
    assert.equal(done.length, 1);

    for (const body of ['', 'null', '[]', '{}', '{"id":"__proto__","box":"x"}', JSON.stringify({ id: mine.id, box: seal({ number: 1 }, nacl.randomBytes(32)) }), 'x'.repeat(200_000)]) {
      assert.equal((await post(`${url}/do`, body).catch(() => ({ status: 403 }))).status, 403);
    }
    phone.remove(mine.id);
    assert.equal((await post(`${url}/do`, mine.pack({ action: 'look' }))).status, 403, 'a removed phone is out');
  } finally {
    await phone.stop();
  }
});

test('an old code does not work any more', async () => {
  const all = await control();
  try {
    all.phone.pair();
    const { secret } = all.phone.pairing;
    all.phone.pairing.until = Date.now() - 1;
    assert.equal((await post(`${all.url}/pair`, { box: seal({ key: Buffer.alloc(32).toString('base64') }, secret) })).status, 403);
    assert.equal(all.phone.info().pairing, null);
    assert.deepEqual(all.phone.settings.phones, []);
  } finally {
    await all.phone.stop();
  }
});

test('hands out the page, and no other file', async () => {
  const { phone, url } = await control();
  try {
    const page = await (await fetch(url)).text();
    for (const [, file] of page.matchAll(/(?:src|href)="([^"]+)"/g)) assert.equal((await fetch(url + file)).status, 200, file);
    for (const file of ['/launcher.json', '/../package.json', '/%2e%2e/main/main.js', '/phone/', '/toString']) assert.equal((await fetch(url + file)).status, 404, file);
    assert.match((await fetch(url)).headers.get('content-security-policy'), /default-src 'none'/);
  } finally {
    await phone.stop();
  }
  await assert.rejects(fetch(url), 'switched off, nothing listens');
});

test('the state is sent only when it changed, without secrets', async () => {
  const all = await control();
  const { phone, server, launcher } = all;
  try {
    server.store.set({ token: 'plain:SECRET', bot: { id: '1', name: 'Bot' } });
    const mine = await pair(all);
    const first = (await mine.ask('look', server.id, {})).value;
    assert.equal(first.state.name, 'Test');
    assert.equal(first.state.deck.length, deck.DEFAULTS.length);
    assert.ok(!JSON.stringify(first).includes('SECRET'));
    assert.ok(!JSON.stringify(first).includes(Buffer.from(mine.key).toString('base64')));
    assert.equal((await mine.ask('look', server.id, { tag: first.tag })).value.state, undefined);
    launcher.emit('notice', { kind: 'warn', text: 'Something' });
    const { notices } = (await mine.ask('look', server.id, { tag: first.tag, notice: first.notice })).value;
    assert.deepEqual(notices.map((one) => one.text), ['Something']);
  } finally {
    await phone.stop();
  }
});

test('a button does its steps on the server, and says what the server answered', async () => {
  const { server, phone } = await control();
  await phone.stop();
  server.server.start({ java: process.execPath, args: ['-e', FAKE], cwd: os.tmpdir(), env: process.env });
  await new Promise((resolve) => { server.server.on('state', (state) => state === 'running' && resolve()); });
  try {
    server.saveDeck([{ name: 'Evening\n§', icon: '<b>', colour: 'pink', steps: [{ do: 'sky', value: 'night' }, { do: 'title', value: 'Say "hi"\nstop' }, { do: 'command', value: '//list' }] }]);
    const [button] = server.deck();
    assert.deepEqual([button.name, button.icon, button.colour], ['Evening', 'star', 'grey']);
    assert.equal(await server.pressButton(button.id), 'Typed list');
    const typed = server.server.lines.filter((line) => line.includes('Typed ')).map((line) => line.split('Typed ')[1]).filter((line) => line !== 'settings list'); // asked after every start
    assert.deepEqual(typed, ['time set night', 'minecraft:title @a title {"text":"Say \\"hi\\" stop"}', 'list']);
    assert.equal(await server.toPlayer('goto', 'Alma', 'Korte'), 'Typed minecraft:tp Alma Korte');
    await assert.rejects(server.pressButton('nothing'), /not there any more/);
  } finally {
    await server.server.stop();
  }
});

test('only known steps and real names reach the console', () => {
  const button = (step) => () => deck.check([{ name: 'x', steps: [step] }]);
  assert.throws(button({ do: 'constructor', value: 'x' }), /Unknown step/);
  assert.throws(button({ do: 'give', value: 'toString' }), /from the list/);
  assert.throws(button({ do: 'wait', value: 1000 }), /whole number/);
  assert.throws(button({ do: 'command', value: ' / ' }), /Fill in/);
  assert.throws(() => deck.check([{ name: '', steps: [{ do: 'wait', value: 1 }] }]), /name/);
  assert.throws(() => deck.toPlayer('goto', 'Alma', '@a'), /not a Minecraft name/);
  assert.throws(() => deck.toPlayer('heal', 'Alma\nstop'), /not a Minecraft name/);
  assert.deepEqual(deck.check(deck.DEFAULTS), deck.DEFAULTS);
  for (const kind of deck.STEPS.filter((one) => one.options && deck.COMMANDS[one.id])) {
    for (const value of Object.keys(kind.options)) assert.ok(deck.COMMANDS[kind.id](value).every((command) => command.startsWith('minecraft:') && !command.includes('undefined')), value);
  }
});

test('only the home network gets an answer', () => {
  for (const near of ['127.0.0.1', '192.168.1.20', '::ffff:10.0.0.5', '172.16.0.1', '172.31.9.9', 'fe80::1', 'fd12:3456::1', '::1']) assert.ok(isNear(near), near);
  for (const far of ['8.8.8.8', '172.32.0.1', '192.169.0.1', '100.64.0.1', '2001:db8::1', '', undefined]) assert.ok(!isNear(far), String(far));
});

test('what a phone may do exists, and leaves out files and the token', () => {
  const main = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'main.js'), 'utf8');
  for (const name of ALLOWED) assert.match(main, new RegExp(`^  ${name}: \\(server`, 'm'), name);
  for (const name of ['connectBot', 'addPlugins', 'placeBuild', 'share', 'copySetup', 'writeAsBot', 'readTake']) assert.ok(!ALLOWED.has(name), name);
});

/** The phone's side from outside: the real one, with a fetch that knows our tunnel and our notice board. */
function outside({ board, tunnels }) {
  const code = fs.readFileSync(path.join(__dirname, '..', '..', 'phone-app', 'web', 'find.js'), 'utf8');
  const asked = [];
  const pretend = (url, options) => {
    asked.push(url);
    const { origin, pathname } = new URL(url);
    if (origin === 'https://ntfy.sh') return Promise.resolve(new Response((board[pathname.split('/')[1]] || []).map((message) => JSON.stringify({ message })).join('\n')));
    return tunnels[origin] ? fetch(tunnels[origin] + pathname, options) : Promise.reject(new TypeError('Failed to fetch'));
  };
  const { Computer } = new Function('window', 'fetch', `${code}; return { Computer };`)({ nacl }, pretend);
  return { Computer, asked };
}

/** Stands for cloudflared: says the same lines, with the next address at every start. */
function fakeTunnel(addresses) {
  const file = path.join(temporary(), 'fake.js');
  const count = `${file}.count`;
  const play = (names, counter) => {
    const files = require('fs');
    const n = files.existsSync(counter) ? Number(files.readFileSync(counter)) : 0;
    files.writeFileSync(counter, String(n + 1));
    console.error('INF Requesting new quick Tunnel on trycloudflare.com... https://api.trycloudflare.com');
    console.error(`INF |  ${names[Math.min(n, names.length - 1)]}  |`);
    console.error('INF Registered tunnel connection connIndex=0');
    setInterval(() => {}, 1000);
  };
  fs.writeFileSync(file, `#!${process.execPath}\n(${play})(${JSON.stringify(addresses)}, ${JSON.stringify(count)});\n`, { mode: 0o700 });
  return async () => file;
}

const waitFor = async (what, check) => {
  for (let i = 0; i < 200; i++) {
    if (check()) return;
    await new Promise((resolve) => { setTimeout(resolve, 50); });
  }
  throw new Error(`Waited for: ${what}`);
};

test('from outside: found again under a new address, and an invited helper gets one server and little of it', { skip: process.platform === 'win32' && 'the stand-in program is a script' }, async () => {
  const board = {};
  const tell = async (name, text) => { (board[name] ||= []).push(text); };
  const done = [];
  const act = (name) => (server, ...args) => { done.push([name, server.store.data.name, ...args]); };
  const all = await control({ start: act('start'), command: act('command'), player: act('player'), saveSettings: act('saveSettings') }, { tell, program: fakeTunnel(['https://one-two.trycloudflare.com', 'https://three-four.trycloudflare.com']), reach: async () => true });
  const { phone, launcher, server } = all;
  const other = launcher.adopt(launcher.store.add({ name: 'Secret other', installed: true, root: temporary(), paper: PAPER }));
  launcher.opened = other;
  server.store.set({ features: [{ id: 'troll', name: 'Pranks' }, { id: 'economy', name: 'Money' }] });
  try {
    assert.throws(() => phone.invite(server.id, 'helper'), /From anywhere/);
    await phone.setFar(true);
    await waitFor('the tunnel', () => phone.info().far.state === 'on');
    const tunnels = { 'https://one-two.trycloudflare.com': `http://127.0.0.1:${phone.farServer.address().port}` };
    const { Computer, asked } = outside({ board, tunnels });
    assert.deepEqual(Object.keys(board), [topic(phone.beacon())]);
    assert.ok(!JSON.stringify(board).includes('trycloudflare'), 'the address is locked');

    assert.equal((await fetch(`${Object.values(tunnels)[0]}/`)).status, 403, 'no files');
    assert.throws(() => phone.invite(server.id, 'king'), /may do/);
    const [invite] = phone.invite(server.id, 'helper').invites;
    const [, secret, beacon] = /#pair=([\w-]{43})\.([\w-]{43})$/.exec(invite.link);
    const kept = await new Computer({ beacon }).pair(secret, 'Bela');
    assert.deepEqual(phone.info().invites, [], 'used up');
    await assert.rejects(new Computer({ beacon }).pair(secret, 'Eve'), /does not work any more/);

    const friend = new Computer(kept);
    const { value } = await friend.send('look', undefined, [{}]);
    const seen = JSON.stringify(value);
    for (const secretText of ['Secret other', server.store.data.root, 'economy', 'addresses":{"port', 'whitelist', 'minecraft:kill']) assert.ok(!seen.includes(secretText), secretText);
    assert.equal(value.state.name, 'Test');
    assert.equal(value.state.phone.role, 'helper');
    await friend.send('start', server.id, []);
    await friend.send('setDifficulty', server.id, ['hard']).catch(() => {});
    await friend.send('player', server.id, ['kick', 'Alma']);
    for (const [action, ...args] of [['command', 'op Eve'], ['player', 'op', 'Eve'], ['saveSettings', {}], ['lines'], ['saveDeck', []], ['installPlugin', 'x'], ['link', 'modrinth']]) {
      await assert.rejects(friend.send(action, server.id, args), /may not do this/, action);
    }
    await assert.rejects(friend.send('start', other.id, []), /not in the launcher/);
    assert.deepEqual(done, [['start', 'Test'], ['player', 'Test', 'kick', 'Alma']]);
    other.notice('ok', 'Other news');
    server.notice('ok', 'Own news');
    assert.deepEqual((await friend.send('look', server.id, [{ notice: 0 }])).value.notices.map((one) => one.text), ['Test: Own news']);

    const { value: page } = await friend.send('page', null, [null]);
    assert.ok(page.scripts.length > 10 && page.body.includes('id="page"'));
    assert.deepEqual((await friend.send('page', null, [page.tag])).value, { tag: page.tag });

    // The launcher is opened again: a new address, the same phones.
    await phone.stop();
    delete tunnels['https://one-two.trycloudflare.com'];
    await phone.start();
    await waitFor('the second tunnel', () => phone.info().far.state === 'on');
    tunnels['https://three-four.trycloudflare.com'] = `http://127.0.0.1:${phone.farServer.address().port}`;
    friend.asked = 0;
    assert.equal((await friend.send('look', server.id, [{}])).ok, true);
    assert.equal(friend.url, 'https://three-four.trycloudflare.com');
    assert.ok(asked.filter((url) => url.startsWith('https://ntfy.sh')).length < 8);

    phone.remove(kept.id);
    friend.asked = 0;
    await assert.rejects(friend.send('look', server.id, [{}]), (error) => error.kind === 'gone');
  } finally {
    await phone.stop();
  }
  assert.equal(phone.remote, null);
});

test('an invitation ends after a day, and somebody with everything still has one server only', async () => {
  const all = await control({ command: () => 'typed' });
  const { phone, launcher, server, url } = all;
  const other = launcher.adopt(launcher.store.add({ name: 'Other', installed: true, root: temporary(), paper: PAPER }));
  try {
    phone.remote = { state: 'on', removeAllListeners() {}, stop() {} };
    phone.invite(server.id, 'all');
    phone.save({ invites: phone.settings.invites.map((one) => ({ ...one, until: Date.now() - 1 })) });
    assert.deepEqual(phone.info().invites, []);
    phone.invite(server.id, 'all');
    const secret = phone.invites()[0].secret;
    const key = nacl.randomBytes(32);
    const { id } = open(await (await post(`${url}/pair`, { box: seal({ key: Buffer.from(key).toString('base64'), name: 'Friend' }, secret) })).text(), key);
    let last = Date.now() * 1000;
    const ask = async (action, on, ...args) => open(await (await post(`${url}/do`, { id, box: seal({ number: ++last, action, server: on, args }, key) })).text(), key);
    assert.equal((await ask('command', server.id, 'list')).value, 'typed');
    assert.match((await ask('command', other.id, 'list')).error, /not in the launcher/);
    assert.deepEqual((await ask('look', other.id, {})).value.state.servers.map((one) => one.name), ['Test']);
  } finally {
    await phone.stop();
  }
});

test('the way in is opened again when its program ends', { skip: process.platform === 'win32' && 'as above' }, async () => {
  const told = [];
  const remote = new Remote({ folder: temporary(), key: nacl.randomBytes(32), seal, program: fakeTunnel(['https://a-b.trycloudflare.com']), tell: async (name) => told.push(name), reach: async () => true });
  remote.start(1);
  await waitFor('the tunnel', () => remote.state === 'on');
  remote.child.kill();
  await waitFor('the end', () => remote.state === 'problem');
  assert.match(remote.problem, /closed by itself/);
  assert.equal(remote.url, null);
  remote.stop();
  assert.equal(remote.state, 'off');
  assert.equal(told.length, 1);
});

test('the program of Cloudflare has its checksum for every system', () => {
  for (const [name, one] of Object.entries(PROGRAMS)) assert.match(one.sha256, /^[0-9a-f]{64}$/, name);
});

test('every picture exists, a helper may do nothing unknown, and the page has no emoji', () => {
  const { icons } = new Function(`${fs.readFileSync(path.join(__dirname, '..', 'src', 'phone', 'icons.js'), 'utf8')}; return { icons: PICTURES };`)();
  for (const name of deck.ICONS) assert.ok(Object.hasOwn(icons, name), name);
  for (const file of fs.readdirSync(path.join(__dirname, '..', 'src', 'phone')).filter((one) => one.endsWith('.js'))) {
    const text = fs.readFileSync(path.join(__dirname, '..', 'src', 'phone', file), 'utf8');
    assert.doesNotMatch(text, /\p{Extended_Pictographic}/u, file);
    for (const [, name] of text.matchAll(/(?:\bicon\(|picture: )'([a-z0-9-]+)'/g)) assert.ok(Object.hasOwn(icons, name), `${file}: ${name}`);
  }
  for (const name of ['command', 'saveSettings', 'installPlugin', 'saveDeck', 'deleteBackup', 'restoreBackup', 'setFeature']) assert.ok(!HELPER.has(name), name);
});
