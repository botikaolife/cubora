'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { after, beforeEach, test } = require('node:test');
const sources = require('../src/main/core/sources');
const { Launcher } = require('../src/main/core/launcher');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const KEY = 'ab'.repeat(32);
const AGENT = 'agent-1';

// Stands in for the playit program: asks the stand-in website for its tunnels and passes them on.
const PROGRAM = path.join(temporary(), 'program.js');
fs.writeFileSync(PROGRAM, `
const key = /"(\\w+)"/.exec(require('fs').readFileSync(process.argv[process.argv.indexOf('--secret-path') + 1], 'utf8'))[1];
const send = (kind, data) => process.stdout.write(JSON.stringify({ message_kind: kind, data: { ipc_version: 3, ...data } }) + '\\n');
const look = async () => {
  const answer = await (await fetch(process.env.API_BASE + '/v1/agents/rundata', { method: 'POST', headers: { Authorization: 'Agent-Key ' + key } })).json();
  if (answer.status === 'success') send('event', { event: { type: 'lifecycle', data: { state: 'running', data: answer.data } } });
};
send('hello', { protocol: { ipc_version: 3 } });
process.stdin.on('data', () => { send('response', { request_id: 1, response: { type: 'subscribe', data: { snapshot: { lifecycle: { state: 'starting' } } } } }); look(); setInterval(look, 50); });
process.stdin.on('end', () => process.exit(0));
`);

/** Stands in for api.playit.gg, with the answers and the strictness its own clients are written for. */
const site = { tunnels: [], calls: [], approved: false, refuse: null, programs: 0 };
const server = http.createServer(async (req, res) => {
  let body = '';
  for await (const part of req) body += part;
  const sent = body ? JSON.parse(body) : {};
  const answer = (status, data) => { res.writeHead(status === 'success' ? 200 : 400).end(JSON.stringify({ status, data })); };
  if (req.url !== '/v1/agents/rundata' && !req.url.startsWith('/claim')) site.calls.push([req.url, sent]);
  if (req.url === '/claim/setup') return answer('success', site.approved ? 'UserAccepted' : 'WaitingForUser');
  if (req.url === '/claim/exchange') return answer('success', { secret_key: KEY });
  if (site.refuse === req.url) return answer('fail', 'RequiresVerifiedAccount');
  if (req.headers.authorization !== `Agent-Key ${KEY}` || site.removed) return answer('error', { type: 'auth', message: 'InvalidAgentKey' });
  const one = site.tunnels.find((tunnel) => tunnel.id === sent.tunnel_id);
  switch (req.url) {
    case '/v1/agents/rundata':
      return answer('success', { agent_id: AGENT, tunnels: site.tunnels.filter((tunnel) => tunnel.origin.details.agent_id === AGENT)
        .map((tunnel) => ({ id: tunnel.id, display_address: `${tunnel.id}.joinmc.link`, is_disabled: !tunnel.user_enabled })) });
    case '/v1/tunnels/list': return answer('success', { tunnels: site.tunnels });
    case '/v1/tunnels/create':
      site.tunnels.push({ id: `t${site.tunnels.length}`, tunnel_type: sent.protocol.details, user_enabled: sent.enabled,
        origin: { type: 'agent', details: { agent_id: sent.origin.data.agent_id, config_data: sent.origin.data.config } } });
      return answer('success', { id: site.tunnels.at(-1).id });
    case '/v1/tunnels/config': one.origin.details.config_data = sent.new_config; return answer('success', {});
    case '/tunnels/enable': one.user_enabled = sent.enabled; return answer('success', {});
    case '/tunnels/delete': site.tunnels = site.tunnels.filter((tunnel) => tunnel !== one); return answer('success', {});
    default: return answer('error', { type: 'path-not-found', message: { path: req.url } });
  }
});
const listening = new Promise((resolve) => { server.listen(0, '127.0.0.1', resolve); });

const opened = [];
const launchers = [];
async function launcherWith(names, dataDir = temporary()) {
  await listening;
  sources.playitApi = `http://127.0.0.1:${server.address().port}`;
  const launcher = new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x, openPage: (url) => opened.push(url) });
  launchers.push(launcher);
  Object.assign(launcher.friends, { program: async () => ({ file: process.execPath, args: [PROGRAM] }), pollMs: 20, retryMs: 100 });
  const servers = names.map((name) => launcher.adopt(launcher.store.add({ name, installed: true, root: temporary(), paper: { version: '1.21.11', build: 1 } })));
  return { launcher, friends: launcher.friends, servers, dataDir };
}

async function until(what, check) {
  for (const end = Date.now() + 10_000; !check(); await new Promise((resolve) => { setTimeout(resolve, 20); })) {
    if (Date.now() > end) throw new Error(`Waited too long for: ${what}`);
  }
}
const phase = (friends, one) => friends.snapshot(one).phase;
const portOf = (tunnel) => tunnel.origin.details.config_data.fields.find((field) => field.name === 'local_port').value;

beforeEach(() => { Object.assign(site, { tunnels: [], calls: [], approved: false, refuse: null, removed: false }); opened.length = 0; });
after(async () => {
  for (const launcher of launchers) await launcher.friends.close();
  server.close();
});

test('one approval in the browser gives an address, also while the server is off', async () => {
  const { friends, servers: [a], dataDir } = await launcherWith(['Árvíz']);
  assert.equal(phase(friends, a), 'off');
  await friends.turnOn(a);
  assert.match(opened[0], /^https:\/\/playit\.gg\/claim\/[0-9a-f]{10}$/);
  assert.equal(phase(friends, a), 'browser');
  site.approved = true;
  await until('the address', () => phase(friends, a) === 'waiting');
  assert.equal(friends.snapshot(a).address, 't0.joinmc.link');
  assert.equal(portOf(site.tunnels[0]), '25565');
  await until('the program to stop, nobody can join anyway', () => !friends.daemon);
  if (process.platform !== 'win32') assert.equal(fs.statSync(path.join(dataDir, 'playit', 'playit.toml')).mode & 0o077, 0);

  a.server.setState('starting');
  a.server.setState('running');
  await until('friends can join', () => phase(friends, a) === 'on');
  assert.equal(site.tunnels.length, 1, 'the address stays the same');
  assert.equal(opened.length, 1);
  a.server.setState('stopped');
  await until('the program to stop', () => !friends.daemon);
  assert.equal(phase(friends, a), 'waiting');
});

test('with two servers on one port, only the one that is on can be reached', async () => {
  const { launcher, friends, servers: [a, b] } = await launcherWith(['A', 'B']);
  site.approved = true;
  await friends.turnOn(a);
  await until('the first address', () => phase(friends, a) === 'waiting');
  await friends.turnOn(b);
  await until('the second address', () => phase(friends, b) === 'waiting');
  assert.equal(opened.length, 1, 'the browser is needed once');
  const enabled = () => site.tunnels.map((tunnel) => tunnel.user_enabled);
  b.server.setState('running');
  await until('B', () => phase(friends, b) === 'on');
  assert.deepEqual(enabled(), [false, true]);
  assert.equal(phase(friends, a), 'waiting');
  friends.turnOff(b);
  await until('B closed', () => !friends.daemon);
  a.port = () => 25570;
  a.server.setState('running');
  await until('A', () => phase(friends, a) === 'on');
  assert.deepEqual(enabled(), [true, false]);
  assert.equal(portOf(site.tunnels[0]), '25570', 'a new port is passed on');
  b.server.setState('stopped');
  launcher.forget(b.id);
  await until('its address to be deleted', () => site.tunnels.length === 1);
});

test('a no from playit is told, and tried again', async () => {
  const { friends, servers: [a] } = await launcherWith(['A']);
  Object.assign(site, { approved: true, refuse: '/v1/tunnels/create' });
  await friends.turnOn(a);
  await until('the problem', () => phase(friends, a) === 'problem');
  assert.match(friends.snapshot(a).problem.text, /confirm your email/);
  site.refuse = null;
  await until('the address', () => friends.snapshot(a).address);
  assert.equal(friends.snapshot(a).problem, null);
});

test('cancelling, and a computer that was removed at playit', async () => {
  const { friends, servers: [a] } = await launcherWith(['A']);
  await friends.turnOn(a);
  friends.cancelClaim();
  assert.equal(phase(friends, a), 'off');
  site.approved = true;
  await new Promise((resolve) => { setTimeout(resolve, 100); });
  assert.equal(friends.secret(), null, 'a late approval does nothing');
  await friends.turnOn(a);
  await until('the address', () => phase(friends, a) === 'waiting');
  site.removed = true;
  a.server.setState('running');
  await until('the key to be forgotten', () => !friends.secret());
  await friends.work;
  const now = friends.snapshot(a);
  assert.deepEqual([now.phase, now.address], ['off', null]);
  assert.match(now.problem.text, /no longer connected/);
});

test('with Bedrock players let in, there is a second address, and a no to it does not hold up the first', async () => {
  const { friends, servers: [a] } = await launcherWith(['A']);
  a.bedrock = () => ({ on: true, online: false, port: 19132, mediaPort: 19133 });
  site.approved = true;
  await friends.turnOn(a);
  await until('both addresses', () => friends.snapshot(a).address && friends.snapshot(a).bedrock.address);
  assert.deepEqual(site.tunnels.map((tunnel) => [tunnel.tunnel_type, portOf(tunnel)]), [['minecraft-java', '25565'], ['nethernet', '19133']]);
  assert.equal(friends.snapshot(a).bedrock.address, 't1.joinmc.link');
  await until('the program to stop', () => !friends.daemon);

  const { friends: other, servers: [b] } = await launcherWith(['B']);
  Object.assign(site, { tunnels: [], refuse: null });
  b.bedrock = a.bedrock;
  const create = other.addBedrock.bind(other);
  other.addBedrock = async (...args) => { site.refuse = '/v1/tunnels/create'; try { await create(...args); } finally { site.refuse = null; } };
  await other.turnOn(b);
  await until('the Java address', () => phase(other, b) === 'waiting');
  assert.match(other.snapshot(b).bedrock.problem, /make it yourself/);
});
