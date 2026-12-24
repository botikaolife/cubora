'use strict';

const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const path = require('node:path');
const playit = require('./playit');
const { UserError } = require('./net');

const CLAIM_MS = 15 * 60_000;
const WEBSITE = 'https://playit.gg/';
const JAVA = 'minecraft-java';
const BEDROCK = 'nethernet'; // Bedrock Edition since 26.60

/**
 * One public address for each server, through playit.gg. The user signs in there once, in the browser; after that this
 * computer has a key, and everything else happens here. `sync` compares what should be with what is and does the rest,
 * so every change (a server starts, the port is another one, the switch is turned) only has to call it.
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
    this.problem = null; // { text, link }
    this.refused = new Map(); // server id -> why playit.gg would not make its Bedrock address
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
    for (const server of this.servers()) server.store.set({ online: false, tunnel: null, bedrockTunnel: null });
    this.refused.clear();
    this.giveUp();
  }

  leave() {
    this.forgetAccount();
    this.problem = null;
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
    this.refused.delete(server.id);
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

  /** The server leaves the launcher, so nobody needs its address any more. */
  drop(server) {
    const secret = this.secret();
    // When this fails, sync still keeps the address closed.
    for (const tunnel of [server.store.data.tunnel, server.store.data.bedrockTunnel]) {
      if (tunnel && secret) playit.api('/tunnels/delete', { tunnel_id: tunnel.id }, secret).catch(() => {});
    }
  }

  /** On, or without an address so far: that one is made right away, also while the server is off. */
  needs(server) {
    const { online, tunnel, bedrockTunnel } = server.store.data;
    return online && (['starting', 'running'].includes(server.server.state) || !tunnel?.address
      || (!bedrockTunnel?.address && !this.refused.has(server.id) && server.bedrock().on));
  }

  snapshot(server) {
    const { online, tunnel } = server.store.data;
    const known = Boolean(this.secret());
    const live = this.daemon?.lifecycle.state === 'running' && this.daemon.lifecycle.data.tunnels.some((one) => one.id === tunnel?.id && !one.is_disabled);
    const phase = this.claim && online ? 'browser'
      : !online || !known ? 'off'
        : tunnel?.address && !this.needs(server) ? 'waiting'
          : this.problem ? 'problem'
            : live && server.server.state === 'running' ? 'on' : 'connecting';
    const bedrock = { address: server.store.data.bedrockTunnel?.address || null, problem: this.refused.get(server.id) || null };
    return { phase, known, bedrock, address: tunnel?.address || null, problem: this.problem, guest: Boolean(this.loginLink()) };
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
        this.fail(error, /Limit|Premium/.test(error.code || '') ? 'playitTunnels' : null);
        this.retryLater();
      }
      this.changed();
    }
  }

  retryLater() {
    clearTimeout(this.retry);
    if (!this.closed) this.retry = setTimeout(() => this.sync(), this.retryMs).unref();
  }

  async step() {
    const secret = this.secret();
    const needed = () => this.servers().filter((server) => this.needs(server));
    if (this.closed || !secret || !needed().length) {
      await this.stopDaemon();
      return;
    }
    const program = await this.program();
    if (!this.store.data.playitAgent) {
      this.store.data.playitAgent = (await playit.api('/v1/agents/rundata', {}, secret)).agent_id;
      this.store.save();
    }
    const agent = this.store.data.playitAgent;
    const listed = (await playit.api('/v1/tunnels/list', {}, secret)).tunnels;
    const ours = listed.filter((one) => [JAVA, BEDROCK].includes(one.tunnel_type) && one.origin?.type === 'agent' && one.origin.details?.agent_id === agent);
    // Before the program starts: two servers can have the same port, so only the addresses of those that are on may be open.
    for (const tunnel of ours) {
      const bedrock = tunnel.tunnel_type === BEDROCK;
      const server = this.servers().find((one) => one.store.data[bedrock ? 'bedrockTunnel' : 'tunnel']?.id === tunnel.id);
      const open = Boolean(server) && this.needs(server) && (!bedrock || server.bedrock().on);
      const port = tunnel.origin.details.config_data?.fields?.find((field) => field.name === 'local_port')?.value;
      const wanted = open && (bedrock ? server.bedrock().mediaPort : server.port());
      if (open && port !== String(wanted)) await playit.api('/v1/tunnels/config', { tunnel_id: tunnel.id, new_config: this.target(wanted) }, secret);
      if (tunnel.user_enabled !== open) await playit.api('/tunnels/enable', { tunnel_id: tunnel.id, enabled: open }, secret);
    }
    if (!this.daemon) this.startDaemon(program);
    // playit.gg checks a new address against the version of the program, so that has to be connected.
    await this.daemon.connected(60_000);
    for (const server of needed()) {
      if (ours.some((one) => one.id === server.store.data.tunnel?.id)) continue;
      const { id } = await playit.api('/v1/tunnels/create', {
        name: server.store.data.name.normalize('NFKD').replace(/[^A-Za-z0-9 _-]/g, '').trim().slice(0, 30) || 'Minecraft',
        protocol: { type: 'tunnel-type', details: JAVA },
        origin: { type: 'agent', data: { agent_id: agent, config: this.target(server.port()) } },
        endpoint: { type: 'region', details: { region: 'global' } },
        enabled: true,
      }, secret);
      server.store.set({ tunnel: { id, address: null } });
    }
    for (const server of needed()) await this.addBedrock(server, ours, agent, secret);
    this.problem = null;
    this.look();
  }

  /** The second address, for phones and consoles. When playit.gg says no, friends on Java are not held up. */
  async addBedrock(server, ours, agent, secret) {
    const { on, mediaPort } = server.bedrock();
    if (!on || this.refused.has(server.id) || ours.some((one) => one.id === server.store.data.bedrockTunnel?.id)) return;
    // One that was made on the website, or left over, is taken over.
    const taken = new Set(this.servers().map((one) => one.store.data.bedrockTunnel?.id));
    const free = ours.find((one) => one.tunnel_type === BEDROCK && !taken.has(one.id));
    if (free) {
      server.store.set({ bedrockTunnel: { id: free.id, address: null } });
      this.again = true; // for its port and switch
      return;
    }
    try {
      const { id } = await playit.api('/v1/tunnels/create', {
        name: 'Minecraft Bedrock',
        protocol: { type: 'tunnel-type', details: BEDROCK },
        origin: { type: 'agent', data: { agent_id: agent, config: this.target(mediaPort) } },
        endpoint: { type: 'region', details: { region: 'global' } },
        enabled: true,
      }, secret);
      server.store.set({ bedrockTunnel: { id, address: null } });
    } catch (error) {
      if (!error.code || error.signedOut) throw error;
      this.refused.set(server.id, `${error.message} You can make it yourself on playit.gg: new tunnel, type Minecraft Bedrock (NetherNet). The launcher then finds it.`);
    }
  }

  target(port) {
    return { fields: [{ name: 'local_ip', value: '127.0.0.1' }, { name: 'local_port', value: String(port) }] };
  }

  startDaemon(program) {
    const daemon = new playit.Daemon(program, this.folder, this.secretFile);
    this.daemon = daemon;
    daemon.on('lifecycle', () => this.daemon === daemon && this.look());
    daemon.on('exit', () => {
      if (this.daemon !== daemon) return;
      this.daemon = null;
      this.changed();
      if (!this.again) this.retryLater();
    });
  }

  async stopDaemon() {
    const { daemon } = this;
    this.daemon = null;
    await daemon?.stop();
  }

  /** Takes over what the program says: the addresses, and what is wrong. Comes every few seconds. */
  look() {
    const { state, data } = this.daemon?.lifecycle || {};
    const before = JSON.stringify(this.seen);
    if (state === 'running') {
      this.problem = null;
      let found = false;
      for (const server of this.servers()) {
        const { bedrockTunnel } = server.store.data;
        const other = bedrockTunnel && data.tunnels.find((one) => one.id === bedrockTunnel.id);
        // Players type this name and Bedrock's usual port, whatever port playit.gg shows.
        const name = other?.display_address?.replace(/:\d+$/, '');
        if (name && name !== bedrockTunnel.address) {
          server.store.set({ bedrockTunnel: { ...bedrockTunnel, address: name } });
          found = true;
        }
        const { tunnel } = server.store.data;
        const live = tunnel && data.tunnels.find((one) => one.id === tunnel.id);
        if (!live) continue;
        if (live.display_address && live.display_address !== tunnel.address) {
          server.store.set({ tunnel: { ...tunnel, address: live.display_address } });
          this.emit('notice', { kind: 'ok', text: `The address of ${server.store.data.name} is ${live.display_address}` });
          found = true;
          server.tellAddress?.();
        }
      }
      if (found) this.sync(); // it may only have been on to get the address
    } else if (state === 'disabled_over_limit') {
      this.problem = { text: 'Your playit.gg account is used on too many computers. Remove one there.', link: 'playitComputers' };
    } else if (state === 'waiting_for_secret' || state === 'has_invalid_secret') {
      this.sync(); // the API says whether the key is still good
    } else if (state === 'error') {
      this.problem = { text: 'playit.gg can not be reached right now. The launcher keeps trying.', link: null };
    }
    this.seen = { state, problem: this.problem, tunnels: data?.tunnels, login: this.loginLink() };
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
