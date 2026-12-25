'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const nacl = require('tweetnacl');
const deck = require('../src/main/core/deck');
const { Launcher } = require('../src/main/core/launcher');
const { ALLOWED, PhoneControl, isNear, open, seal } = require('../src/main/core/phone');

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

async function control(actions = {}) {
  const dataDir = temporary();
  const launcher = new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  const server = launcher.adopt(launcher.store.add({ name: 'Test', installed: true, root: temporary(), paper: PAPER }));
  launcher.store.data.phone = { on: true, port: 40000 + Math.floor(Math.random() * 20000), phones: [] };
  const phone = new PhoneControl({ launcher, actions, links: { modrinth: 'https://modrinth.com' }, protect: (x) => x, reveal: (x) => x, addresses: () => ['127.0.0.1'] });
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
    server.saveDeck([{ name: 'Evening\n§', icon: '🌙', colour: 'pink', steps: [{ do: 'sky', value: 'night' }, { do: 'title', value: 'Say "hi"\nstop' }, { do: 'command', value: '//list' }] }]);
    const [button] = server.deck();
    assert.deepEqual([button.name, button.icon, button.colour], ['Evening', '🌙', 'grey']);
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
