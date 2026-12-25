'use strict';

const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const path = require('node:path');
const leftover = require('./leftover');
const playit = require('./playit');
const { UserError } = require('./net');

const CLAIM_MS = 15 * 60_000;
const WEBSITE = 'https://playit.gg/';
const JAVA = 'minecraft-java';
const BEDROCK = 'nethernet'; // Bedrock Edition since 26.60
/** The two kinds of addresses, and where a server remembers its own. */
const KINDS = { [JAVA]: 'tunnel', [BEDROCK]: 'bedrockTunnel' };
const SETTLE_MS = 60_000; // a tunnel that was just made may be missing from playit's list
const SLOW_MS = 3 * 60_000; // an address that takes longer needs a word
const SOON_MS = 4000; // how often to look while an address is being made
const AGAIN_MS = 5 * 60_000; // how long a no from playit.gg counts, when nothing changes there
const CHECK_MS = 60_000; // how often a page may look whether the addresses are still there

/** What players type for a tunnel in playit's list: its own name when it has one, else what playit.gg gave it. */
function addressOf(tunnel) {
  const all = tunnel.connect_addresses || [];
  const one = all.find((each) => each.type === 'domain') || all.find((each) => each.type === 'auto');
  return typeof one?.value?.address === 'string' ? one.value.address : null;
}

/**
 * The public addresses of the servers, through playit.gg. The user signs in there once, in the browser; after that this
 * computer has a key, and everything else happens here. `sync` compares what should be with what is and does the rest,
 * so every change (a server starts, the port is another one, the switch is turned) only has to call it.
 *
 * A free account has room for only a few addresses, so the servers share: one address leads to whichever of them is on.
 * A second one is only made when two servers are on at the same time. An address can also disappear, because the user
 * deleted it on the website; `sync` notices and makes another.
 * Emits "state" (something to redraw) and "notice" ({ kind, text }).
 */
class Friends extends EventEmitter {
  /**
   * @param {{ store: object, servers: () => object[], folder: string, openPage: (url: string) => void,
   *   program?: () => Promise<{ file: string, args: string[] }>, pollMs?: number, retryMs?: number }} options
   */
  constructor({ store, servers, folder, openPage, program, pollMs = 3000, retryMs = 30_000 }) {
    super();
    Object.assign(this, { store, servers, folder, openPage, pollMs, retryMs });
    this.program = program || (() => playit.ensureProgram(folder));
    this.secretFile = path.join(folder, 'playit.toml');
    this.claim = null; // { url } while the browser page waits for the user
    this.daemon = null;
    this.problem = null; // { text, link }: what went wrong in the last sync
    this.trouble = null; // the same, from the program
    this.refused = new Map(); // `${server id} ${kind}` -> { text, link, limit, count }: why it has no address
    this.made = new Map(); // tunnel id -> when it was first seen without an address
    this.unusable = new Map(); // tunnel id -> the reason the program gave for one that will never work
    this.listed = null; // what playit.gg last said about the tunnels of the account
    this.checkWanted = false;
    this.checkedAt = 0;
    this.closed = false;
  }

  // ---- the key of this computer --------------------------------------------------------------------

  /** Kept in the file the playit program reads, for this user only. */
  secret() {
    try {
      return /^secret_key = "(\w+)"/m.exec(fs.readFileSync(this.secretFile, 'utf8'))?.[1] || null;
    } catch {
      return null;
    }
  }

  /** Opens the page where the user signs in and allows this computer, and waits for that in the background. */
  async askInBrowser() {
    const code = crypto.randomBytes(5).toString('hex');
    const claim = { url: `${WEBSITE}claim/${code}` };
    const step = () => playit.api('/claim/setup', { code, agent_type: 'self-managed', version: `playit ${playit.VERSION}` });
    this.claim = claim;
    try {
      await step(); // the page only knows the code after this
    } catch (error) {
      if (this.claim === claim) this.claim = null;
      throw error;
    }
    if (this.claim !== claim) return; // cancelled meanwhile
    this.openPage(claim.url);
    this.waitForUser(claim, code, step).catch((error) => {
      if (this.claim !== claim) return;
      this.giveUp();
      this.fail(error);
    });
  }

  async waitForUser(claim, code, step) {
    for (const end = Date.now() + CLAIM_MS; ;) {
      await new Promise((resolve) => { setTimeout(resolve, this.pollMs).unref(); });
      if (this.claim !== claim || this.closed) return;
      if (Date.now() > end) throw new UserError('Nobody approved this computer on playit.gg. Try again when you have a minute.');
      let answer;
      try {
        answer = await step();
      } catch (error) {
        if (error.code) throw error.code === 'CodeExpired' ? new UserError('The page on playit.gg expired. Try again.') : error;
        continue; // no connection for a moment
      }
      if (this.claim !== claim) return;
      if (answer === 'UserRejected') throw new UserError('This computer was not approved on playit.gg.');
      if (answer !== 'UserAccepted') continue;
      const { secret_key: secret } = await playit.api('/claim/exchange', { code });
      if (this.claim !== claim) return;
      if (!/^\w{16,}$/.test(secret || '')) throw new UserError('playit.gg sent an answer the launcher does not understand. Update the launcher.');
      fs.mkdirSync(this.folder, { recursive: true });
      fs.writeFileSync(this.secretFile, `secret_key = "${secret}"\n`, { mode: 0o600 });
      this.claim = null;
      this.changed();
      this.sync();
      return;
    }
  }

  cancelClaim() {
    this.giveUp();
    this.changed();
  }

  /** Without a key no server can be online. */
  giveUp() {
    this.claim = null;
    for (const server of this.servers()) if (server.store.data.online) server.store.set({ online: false });
  }

  /** Forgets the account on this computer. At playit.gg the addresses stay until the user deletes them. */
  forgetAccount() {
    fs.rmSync(this.secretFile, { force: true });
    this.store.data.playitAgent = null;
    for (const server of this.servers()) {
      if (server.store.data.bedrockTunnel) server.store.set({ bedrockStale: true });
      server.store.set({ online: false, tunnel: null, bedrockTunnel: null });
    }
    this.refused.clear();
    this.listed = null;
    this.giveUp();
  }

  /** The addresses go with it. Left behind, they would fill the free account, and nobody here could use them. */
  async leave() {
    const secret = this.secret();
    const ids = new Set(this.servers().flatMap((one) => Object.values(KINDS).map((key) => one.store.data[key]?.id)).filter(Boolean));
    if (secret) await Promise.allSettled([...ids].map((id) => playit.api('/tunnels/delete', { tunnel_id: id }, secret)));
    this.forgetAccount();
    this.problem = null;
    this.trouble = null;
    this.changed();
    this.sync();
    this.daemon?.stop();
  }

  /** For guests: the page where they turn it into an account, so that they can not lose the address. */
  loginLink() {
    const link = this.daemon?.lifecycle.data?.login_link;
    return typeof link === 'string' && link.startsWith(WEBSITE) ? link : null;
  }

  // ---- one server ----------------------------------------------------------------------------------

  async turnOn(server) {
    server.needInstalled();
    this.problem = null;
    this.allowAgain(server);
    server.store.set({ online: true });
    if (!this.secret() && !this.claim) {
      try {
        await this.askInBrowser();
      } catch (error) {
        this.giveUp();
        this.changed();
        throw error;
      }
    }
    this.changed();
    this.sync();
  }

  /** Nobody gets in any more. The address is kept for the next time. */
  turnOff(server) {
    server.store.set({ online: false });
    this.problem = null;
    this.changed();
    this.sync();
    if (!this.servers().some((one) => this.needs(one))) this.daemon?.stop(); // does not wait for what sync is doing
  }

  /** The server leaves the launcher, so nobody needs its address any more, unless another server has the same one. */
  drop(server) {
    const secret = this.secret();
    // When this fails, sync still keeps the address closed.
    for (const key of Object.values(KINDS)) {
      const id = server.store.data[key]?.id;
      if (id && secret && !this.holders(key, id).some((one) => one !== server)) playit.api('/tunnels/delete', { tunnel_id: id }, secret).catch(() => {});
    }
  }

  holders(key, id) {
    return this.servers().filter((one) => one.store.data[key]?.id === id);
  }

  allowAgain(server) {
    for (const kind of Object.keys(KINDS)) this.refused.delete(`${server.id} ${kind}`);
  }

  active(server) {
    return server.store.data.online && ['starting', 'running'].includes(server.server.state);
  }

  wants(server, kind) {
    return server.store.data.online && (kind === JAVA || server.bedrock().on);
  }

  lacks(server, kind) {
    return this.wants(server, kind) && !server.store.data[KINDS[kind]]?.address && !this.no(server, kind);
  }

  /** Why it has no address. When the account is full, the address for Java comes first. */
  no(server, kind) {
    const java = this.refused.get(`${server.id} ${JAVA}`);
    return this.refused.get(`${server.id} ${kind}`) || (java?.limit ? java : undefined);
  }

  /** On, or without an address so far: that one is made right away, also while the server is off. */
  needs(server) {
    return this.active(server) || this.lacks(server, JAVA) || this.lacks(server, BEDROCK);
  }

  snapshot(server) {
    const { online, tunnel, bedrockTunnel } = server.store.data;
    const known = Boolean(this.secret());
    // With two that are on, the shared address still leads to the other one until this one has its own.
    const mine = Boolean(tunnel) && this.inOrder().find((one) => one.store.data.tunnel?.id === tunnel.id) === server;
    const live = mine && this.daemon?.lifecycle.state === 'running' && this.daemon.lifecycle.data.tunnels.some((one) => one.id === tunnel?.id && !one.is_disabled);
    const refused = this.refused.get(`${server.id} ${JAVA}`);
    const problem = refused || this.problem || this.trouble;
    const phase = this.claim && online ? 'browser'
      : !online || !known ? 'off'
        : refused ? 'problem'
          : tunnel?.address && !this.active(server) ? 'waiting'
            : problem ? 'problem'
              : live && server.server.state === 'running' ? 'on' : 'connecting';
    const no = bedrockTunnel?.address ? null : this.no(server, BEDROCK);
    const bedrock = { address: bedrockTunnel?.address || null, made: Boolean(bedrockTunnel), problem: no?.text || null, limit: Boolean(no?.limit) };
    return {
      phase, known, bedrock, address: tunnel?.address || null, guest: Boolean(this.loginLink()),
      shared: Boolean(tunnel) && this.holders('tunnel', tunnel.id).length > 1,
      problem: problem && { text: problem.text, link: problem.link, limit: Boolean(problem.limit) },
    };
  }

  /** What is in the playit.gg account, so that the user can make room: [{ id, name, bedrock, address, here, servers, on }]. */
  async tunnels() {
    const secret = this.secret();
    if (!secret) return [];
    this.listed = (await playit.api('/v1/tunnels/list', {}, secret)).tunnels;
    return this.listed.map((one) => {
      const holders = Object.values(KINDS).flatMap((key) => this.holders(key, one.id));
      return {
        id: one.id, name: one.name || 'Without a name', bedrock: [BEDROCK, 'minecraft-bedrock'].includes(one.tunnel_type), address: addressOf(one),
        here: one.origin?.details?.agent_id === this.store.data.playitAgent, servers: holders.map((server) => server.store.data.name), on: holders.some((server) => this.active(server)),
      };
    });
  }

  /** Deletes one address in the playit.gg account. Whoever had it here gets another. */
  async deleteTunnel(id) {
    const secret = this.secret();
    if (!secret) throw new UserError('This computer is not connected to playit.gg.');
    if (Object.values(KINDS).some((key) => this.holders(key, id).some((one) => this.active(one)))) throw new UserError('This address is in use. Stop the server first.');
    await this.erase(id, secret);
    this.refused.clear(); // there is room now
    this.changed();
    this.sync();
  }

  /** Starts over with one address: the old one is deleted, and everything that was stuck is forgotten. */
  async newAddress(server, bedrock = false) {
    const secret = this.secret();
    const id = server.store.data[bedrock ? 'bedrockTunnel' : 'tunnel']?.id;
    if (secret && id) await this.erase(id, secret);
    this.trouble = null;
    await this.daemon?.stop(); // it may be the part that hangs
    await this.turnOn(server);
  }

  async erase(id, secret) {
    try {
      await playit.api('/tunnels/delete', { tunnel_id: id }, secret);
    } catch (error) {
      if (error.code !== 'TunnelNotFound') throw error;
    }
    this.forgetTunnel(id);
  }

  /** Bedrock settings were copied for one address, so they are worth nothing for the next. */
  forgetTunnel(id) {
    for (const server of this.holders('tunnel', id)) server.store.set({ tunnel: null });
    for (const server of this.holders('bedrockTunnel', id)) server.store.set({ bedrockTunnel: null, bedrockStale: true });
    this.made.delete(id);
    this.unusable.delete(id);
  }

  /** Looks whether the addresses are still there, also while every server is off. */
  check() {
    if (!this.secret() || Date.now() - this.checkedAt < CHECK_MS || !this.servers().some((one) => one.store.data.online)) return;
    this.checkWanted = true;
    this.sync();
  }

  // ---- making it so --------------------------------------------------------------------------------

  changed() {
    this.emit('state');
  }

  fail(error, link = null) {
    this.problem = { text: error instanceof UserError ? error.message : `Something went wrong: ${error.message}`, link };
    this.changed();
  }

  /** Runs one after the other; calls during a run lead to one more. */
  sync() {
    clearTimeout(this.retry);
    this.again = true;
    this.work ??= this.runAll().finally(() => { this.work = null; });
    return this.work;
  }

  async runAll() {
    while (this.again) {
      this.again = false;
      try {
        await this.step();
      } catch (error) {
        if (this.again || this.closed) continue; // what failed is out of date
        if (error.signedOut) {
          this.forgetAccount();
          this.fail(new UserError('This computer is no longer connected to your playit.gg account. Get an address again.'));
          continue;
        }
        if (['AgentNotFound', 'InvalidAgentId'].includes(error.code)) this.store.data.playitAgent = null; // asked again next time
        this.fail(error);
        this.retryLater();
      }
      this.changed();
    }
  }

  retryLater(ms = this.retryMs) {
    clearTimeout(this.retry);
    if (!this.closed) this.retry = setTimeout(() => { this.checkWanted = true; this.sync(); }, ms).unref();
  }

  async step() {
    const secret = this.secret();
    const needed = () => this.servers().filter((server) => this.needs(server));
    const check = this.checkWanted && this.servers().some((server) => server.store.data.online);
    this.checkWanted = false;
    if (this.closed || !secret || (!needed().length && !check)) {
      await this.stopDaemon();
      return;
    }
    if (!this.store.data.playitAgent) {
      this.store.data.playitAgent = (await playit.api('/v1/agents/rundata', {}, secret)).agent_id;
      this.store.save();
    }
    const agent = this.store.data.playitAgent;
    this.checkedAt = Date.now();
    this.listed = (await playit.api('/v1/tunnels/list', {}, secret)).tunnels;
    await this.takeStock(secret);
    const ours = this.listed.filter((one) => Object.hasOwn(KINDS, one.tunnel_type) && one.origin?.type === 'agent' && one.origin.details?.agent_id === agent && !this.unusable.has(one.id));
    for (const kind of Object.keys(KINDS)) this.assign(kind, ours);
    // Before the program starts: only the addresses of servers that are on may be open, and each leads to one server.
    for (const tunnel of ours) {
      const bedrock = tunnel.tunnel_type === BEDROCK;
      const holders = this.holders(KINDS[tunnel.tunnel_type], tunnel.id).filter((one) => this.wants(one, tunnel.tunnel_type));
      const server = holders.find((one) => this.active(one)) || holders.find((one) => this.lacks(one, tunnel.tunnel_type));
      const port = tunnel.origin.details.config_data?.fields?.find((field) => field.name === 'local_port')?.value;
      const wanted = server && (bedrock ? server.bedrock().mediaPort : server.port());
      if (server && port !== String(wanted)) await playit.api('/v1/tunnels/config', { tunnel_id: tunnel.id, new_config: this.target(wanted) }, secret);
      if (tunnel.user_enabled !== Boolean(server)) await playit.api('/tunnels/enable', { tunnel_id: tunnel.id, enabled: Boolean(server) }, secret);
    }
    if (!needed().length) {
      await this.stopDaemon();
      this.done();
      return;
    }
    const program = await this.program();
    if (!this.daemon) {
      await leftover.end(this.folder); // one that outlived its launcher would answer for the same addresses
      this.startDaemon(program);
    }
    // playit.gg checks a new address against the version of the program, so that has to be connected.
    await this.daemon.connected(60_000);
    // Java first: when there is only room for one, that is the one.
    for (const kind of Object.keys(KINDS)) {
      for (const server of this.inOrder()) {
        this.assign(kind, ours); // one that was just made may do for this server too
        if (!server.store.data[KINDS[kind]] && this.lacks(server, kind)) await this.make(server, kind, ours, agent, secret);
      }
    }
    this.done();
    this.look();
  }

  /** Those that are on first, the longest running before the others. */
  inOrder() {
    const at = (server) => (this.active(server) ? server.server.startedAt || 1 : Infinity);
    return this.servers().sort((a, b) => (at(a) === at(b) ? 0 : at(a) - at(b)));
  }

  /** After a sync without errors. While something is still open, it looks again soon. */
  done() {
    this.problem = null;
    if (this.servers().some((one) => Object.keys(KINDS).some((kind) => this.lacks(one, kind)))) this.retryLater(Math.min(SOON_MS, this.retryMs));
    else if (this.refused.size) this.retryLater();
  }

  /** Compares what the servers remember with what playit.gg really has. */
  async takeStock(secret) {
    const before = this.refused.size;
    // Somebody made room on the website, or there was none for another reason: it is worth another try.
    for (const [key, one] of this.refused) {
      if (this.listed.length !== one.count || Date.now() - one.at > AGAIN_MS) this.refused.delete(key);
    }
    for (const [kind, key] of Object.entries(KINDS)) {
      for (const server of this.servers()) {
        const mine = server.store.data[key];
        if (!mine) continue;
        const one = this.listed.find((tunnel) => tunnel.id === mine.id);
        if (!one) {
          if (Date.now() - (this.made.get(mine.id) || 0) < SETTLE_MS) continue;
          if (mine.address && kind === JAVA) this.emit('notice', { kind: 'warn', text: `The address ${mine.address} was deleted on playit.gg. A new one is being made.` });
          this.forgetTunnel(mine.id);
          continue;
        }
        if (mine.address) continue;
        const why = this.unusable.get(one.id) || (!one.public_allocations?.length && one.port_allocation_requests?.find((ask) => ask.status !== 'Pending')?.status);
        if (why) {
          // It would never get an address, and only take up room.
          const holders = this.holders(key, one.id);
          await this.erase(one.id, secret).catch(() => this.forgetTunnel(one.id));
          this.listed = this.listed.filter((tunnel) => tunnel !== one);
          for (const holder of holders) this.refuse(holder, kind, new playit.PlayitError(why));
          continue;
        }
        const address = addressOf(one);
        if (address) this.found(server, key, address);
        else if (!this.made.has(one.id)) this.made.set(one.id, Date.now());
        else if (Date.now() - this.made.get(one.id) > SLOW_MS) this.refuse(server, kind, new UserError('playit.gg is taking unusually long to make the address. The launcher keeps looking; you can also make a new one.'));
      }
    }
    if (before !== this.refused.size) this.changed();
  }

  /** Gives servers without an address one that is already there. */
  assign(kind, ours) {
    const key = KINDS[kind];
    const those = ours.filter((one) => one.tunnel_type === kind);
    const taken = new Set(); // by servers that are on
    for (const server of this.inOrder()) {
      if (!this.wants(server, kind)) continue;
      const on = this.active(server);
      const mine = server.store.data[key];
      // Two that are on can not share. On Bedrock the ports only allow one at a time anyway.
      const clash = on && kind === JAVA && mine && taken.has(mine.id);
      if (!mine || clash) {
        const free = those.filter((one) => one.id !== mine?.id && !(on && kind === JAVA && taken.has(one.id)));
        const one = free.find((each) => !this.holders(key, each.id).length) || (!on && free.find((each) => taken.has(each.id))) || free[0];
        if (one) {
          const known = this.holders(key, one.id)[0]?.store.data[key].address || null;
          server.store.set({ [key]: { id: one.id, address: null } });
          this.refused.delete(`${server.id} ${kind}`);
          if (known || addressOf(one)) this.found(server, key, known || addressOf(one));
        } else if (clash) server.store.set({ [key]: null });
      }
      if (on && server.store.data[key]) taken.add(server.store.data[key].id);
    }
  }

  async make(server, kind, ours, agent, secret) {
    const bedrock = kind === BEDROCK;
    try {
      const { id } = await playit.api('/v1/tunnels/create', {
        name: bedrock ? 'Minecraft Bedrock' : server.store.data.name.normalize('NFKD').replace(/[^A-Za-z0-9 _-]/g, '').trim().slice(0, 30) || 'Minecraft',
        protocol: { type: 'tunnel-type', details: kind },
        origin: { type: 'agent', data: { agent_id: agent, config: this.target(bedrock ? server.bedrock().mediaPort : server.port()) } },
        endpoint: { type: 'region', details: { region: 'global' } },
        enabled: true,
      }, secret);
      this.made.set(id, Date.now());
      ours.push({ id, tunnel_type: kind });
      server.store.set({ [KINDS[kind]]: { id, address: null } });
    } catch (error) {
      if (!error.code || error.signedOut || (!bedrock && !playit.isLimit(error.code))) throw error;
      this.refuse(server, kind, error);
    }
  }

  refuse(server, kind, error) {
    const limit = playit.isLimit(error.code);
    const more = kind === BEDROCK && !limit && error.code ? ' You can make it yourself on playit.gg: new tunnel, type Minecraft Bedrock (NetherNet). The launcher then finds it.' : '';
    this.refused.set(`${server.id} ${kind}`, { text: error.message + more, link: 'playitTunnels', limit, count: this.listed?.length || 0, at: Date.now() });
    this.changed();
  }

  /** Bedrock players type a name and their usual port, whatever port playit.gg shows. */
  found(server, key, address) {
    const mine = server.store.data[key];
    const name = key === 'tunnel' ? address : address.replace(/:\d+$/, '');
    if (!name || name === mine.address) return false;
    server.store.set({ [key]: { ...mine, address: name } });
    this.made.delete(mine.id);
    this.refused.delete(`${server.id} ${key === 'tunnel' ? JAVA : BEDROCK}`);
    if (key === 'tunnel') {
      this.emit('notice', { kind: 'ok', text: `The address of ${server.store.data.name} is ${name}` });
      server.tellAddress?.();
    }
    this.changed();
    return true;
  }

  target(port) {
    return { fields: [{ name: 'local_ip', value: '127.0.0.1' }, { name: 'local_port', value: String(port) }] };
  }

  startDaemon(program) {
    const daemon = new playit.Daemon(program, this.folder, this.secretFile);
    this.daemon = daemon;
    leftover.remember(this.folder, daemon.child?.pid, program.file);
    daemon.on('lifecycle', () => this.daemon === daemon && this.look());
    daemon.on('exit', () => {
      if (this.daemon !== daemon) return;
      this.daemon = null;
      leftover.forget(this.folder);
      this.changed();
      if (!this.again) this.retryLater();
    });
  }

  async stopDaemon() {
    const { daemon } = this;
    this.daemon = null;
    await daemon?.stop();
    if (daemon) leftover.forget(this.folder);
  }

  /** Takes over what the program says: the addresses, and what is wrong. Comes every few seconds. */
  look() {
    const { state, data } = this.daemon?.lifecycle || {};
    const before = JSON.stringify(this.seen);
    if (state === 'running') {
      this.trouble = null; // what the last sync said stays: the program knows nothing of it
      if (this.seen?.state !== state && this.problem) this.sync();
      let again = false;
      for (const server of this.servers()) {
        for (const key of Object.values(KINDS)) {
          const mine = server.store.data[key];
          if (!mine) continue;
          const live = data.tunnels.find((one) => one.id === mine.id);
          const pending = data.pending_tunnels?.find((one) => one.id === mine.id);
          if (live?.display_address) again = this.found(server, key, live.display_address) || again; // it may only have been on to get the address
          else if (/limit/i.test(pending?.status_msg || '') && !this.unusable.has(mine.id)) {
            this.unusable.set(mine.id, 'AccountPortLimitReached');
            this.checkWanted = true;
            again = true;
          } else if (!live && !pending && this.active(server) && Date.now() - Math.max(this.checkedAt, this.made.get(mine.id) || 0) > this.retryMs) {
            this.checkWanted = true; // deleted on the website while the server is on
            again = true;
          }
        }
      }
      if (again) this.sync();
    } else if (state === 'disabled_over_limit') {
      this.trouble = { text: 'Your playit.gg account is used on too many computers. Remove one there.', link: 'playitComputers' };
    } else if (state === 'waiting_for_secret' || state === 'has_invalid_secret') {
      this.sync(); // the API says whether the key is still good
    } else if (state === 'error') {
      this.trouble = { text: 'playit.gg can not be reached right now. The launcher keeps trying.', link: null };
    }
    this.seen = { state, problem: this.trouble, tunnels: data?.tunnels, login: this.loginLink() };
    if (JSON.stringify(this.seen) !== before) this.changed();
  }

  async close() {
    this.closed = true;
    this.claim = null;
    clearTimeout(this.retry);
    await this.stopDaemon();
  }
}

module.exports = { Friends };
