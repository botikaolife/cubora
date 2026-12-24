'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const archive = require('./archive');
const discord = require('./discord');
const places = require('./places');
const { UserError } = require('./net');

const FORMAT = 1;
const LOOK_MS = 60_000; // while the server is on: is it still our turn?
const SIGN_MS = 5 * 60_000; // and how often the others get a sign of life
const STALE_MS = 15 * 60_000;

const ADDRESS = /^[\w-]+(\.[\w-]+)+(:\d{1,5})?$/;

const cleanName = (name) => {
  const text = String(name || '').replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 30);
  if (!text) throw new UserError('Enter your name, so that your friends see who runs the server.');
  return text;
};

/** Reads what a place says. Friends write it, so nothing in it is taken as it is. */
function check(state) {
  if (!state) return null;
  const { world, holder } = state;
  if (state.format > FORMAT) throw new UserError('This server was shared with a newer launcher. Update yours first.');
  if (state.format !== FORMAT || !Number.isInteger(state.turn) || !world || typeof world.ref !== 'string' || !/^[0-9a-f]{64}$/.test(world.sha256)
    || !/^\d+(\.\d+)+$/.test(world.minecraft)) throw new UserError('What is in the shared place is damaged.');
  const text = (value) => String(value ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').slice(0, 64); // as long as a checksum
  return {
    format: FORMAT, name: text(state.name) || 'Minecraft server', turn: state.turn,
    holder: holder ? { name: text(holder.name), nonce: String(holder.nonce), since: Number(holder.since) || 0, seen: Number(holder.seen) || 0, address: typeof holder.address === 'string' && ADDRESS.test(holder.address) ? holder.address : null } : null,
    world: {
      ref: world.ref, sha256: world.sha256, size: Number(world.size) || 0, minecraft: world.minecraft, by: text(world.by), at: Number(world.at) || 0,
      plugin: { version: text(world.plugin?.version), sha256: text(world.plugin?.sha256) },
    },
  };
}

const isStale = (holder) => Date.now() - holder.seen > STALE_MS;

/**
 * One server that friends run in turns, always on one computer at a time. The place they share holds the newest world
 * and says who has the turn. Before a start the turn is taken and the newest world fetched; after a stop the world goes
 * back and the turn is free. Every world has a number, so two computers that did run at once are always noticed, and
 * nobody's world is ever overwritten: what does not fit is kept on its own computer.
 */
class Turns {
  /** @param server the GameServer; its record keeps { place, me, turn, nonce, changed } under "shared" */
  constructor(server, { google = null, settleMs = null } = {}) {
    Object.assign(this, { server, google, settleMs });
    this.state = null; // what the place said last
    this.problem = null;
    this.timer = null;
    this.work = Promise.resolve();
  }

  get mine() {
    return this.server.store.data.shared;
  }

  set(values) {
    this.server.store.set({ shared: { ...this.mine, ...values } });
    this.server.changed();
  }

  place() {
    return places.open(this.mine.place, this.google);
  }

  snapshot() {
    if (!this.mine) return null;
    const { place, me, turn, nonce, changed } = this.mine;
    const { holder, world, turn: newest } = this.state || {};
    return {
      kind: place.kind, folder: place.folder || null, code: place.kind === 'google' ? inviteCode(place.file) : null, owner: Boolean(place.owner), me, holding: Boolean(nonce), changed,
      problem: this.problem, known: Boolean(this.state), behind: newest > turn,
      holder: holder && holder.nonce !== nonce ? { name: holder.name, since: holder.since, stale: isStale(holder), address: holder.address } : null,
      world: world && { at: world.at, by: world.by, size: world.size },
    };
  }

  /** Asks the place how things are, for the window. */
  async look() {
    if (!this.mine) return;
    try {
      this.state = await this.readFrom(this.place());
      this.problem = null;
    } catch (error) {
      this.problem = error.message;
    }
    this.server.changed();
  }

  async readFrom(place) {
    const state = check(await place.read());
    if (!state) throw new UserError('The shared place is empty. Somebody may have deleted it. Stop sharing here, then share the server again.');
    return state;
  }

  /** Something in the server's folder was changed while it was off, so it differs from the shared world. */
  touch() {
    if (this.mine && !this.mine.changed) this.set({ changed: true });
  }

  // ---- beginning and ending it ---------------------------------------------------------------------

  /** `live`: the server is on meanwhile, so the first turn is this computer's. */
  async create(place, me, options, { live = false } = {}) {
    const { server } = this;
    if (this.mine) throw new UserError('This server is shared already.');
    const name = cleanName(me);
    const target = places.open(place, this.google);
    if (await target.read()) throw new UserError('There is already a shared server in this place. Choose an empty folder, or join that server from the start page.');
    await this.saveToken();
    const world = await this.send(target, 1, name, options, live);
    const holder = live ? this.asHolder(name, crypto.randomBytes(8).toString('hex')) : null;
    this.state = { format: FORMAT, name: server.store.data.name, turn: 1, holder, world };
    await target.write(this.state);
    server.store.set({ shared: { place, me: name, turn: 1, nonce: holder?.nonce || null, changed: live } });
    if (live) this.watch();
    server.changed();
  }

  /** A token in Cubora's config file does not travel, so the launcher takes it over before it is lost here too. */
  async saveToken() {
    const { server } = this;
    const token = server.store.data.token ? null : archive.configToken(server.store.serverDir);
    if (!token) return;
    try {
      server.keepToken(await discord.check(token));
    } catch {
      server.notice('warn', 'The bot token in config.yml is not shared. Enter it on the Discord page, or the bot stays offline.');
    }
  }

  /** The others go on without this computer. The server and its world stay here. */
  leave() {
    if (this.mine?.nonce) throw new UserError('Give the server back first, so that your friends can go on.');
    this.state = null;
    this.server.store.set({ shared: null });
    this.server.changed();
  }

  /** What the others see of whoever runs it; with the address for friends, if there is one, so that they can join. */
  asHolder(name, nonce) {
    return { name, nonce, since: Date.now(), seen: Date.now(), address: this.address() };
  }

  address() {
    const { online, tunnel } = this.server.store.data;
    return (online && tunnel?.address) || null;
  }

  // ---- a turn --------------------------------------------------------------------------------------

  /** Takes the turn and makes sure that the newest world is here. `takeOver`: also from someone who gave no sign for long. */
  async begin(options, { takeOver = false, keepMine = false } = {}) {
    if (!this.mine) return;
    const place = this.place();
    let state = await this.readFrom(place);
    if (!(this.mine.nonce && state.holder?.nonce === this.mine.nonce)) {
      if (state.holder && !(takeOver && isStale(state.holder))) {
        this.state = state;
        throw new UserError(`${state.holder.name} is running this server right now. You can start it when ${state.holder.name} has stopped it.`);
      }
      const nonce = crypto.randomBytes(8).toString('hex');
      await place.write({ ...state, holder: this.asHolder(this.mine.me, nonce) });
      await new Promise((resolve) => { setTimeout(resolve, this.settleMs ?? place.settleMs); });
      state = await this.readFrom(place);
      if (state.holder?.nonce !== nonce) throw new UserError(`${state.holder?.name || 'Somebody else'} started this server at the same moment, so it stays off here.`);
      this.set({ nonce });
    }
    this.state = state;
    this.problem = null;
    this.watch(); // a large world takes longer than the others wait for a sign
    try {
      if (state.turn !== this.mine.turn && !keepMine) await this.fetch(place, state, options);
      if (!this.mine.nonce) throw new UserError('Somebody else started this server meanwhile, so it stays off here.');
    } catch (error) {
      await this.release();
      throw error;
    }
  }

  async fetch(place, state, options) {
    const file = path.join(this.server.dataDir, 'download', `shared-${this.server.id}.zip`);
    try {
      const packed = await place.get(state.world, file, options('fetch'));
      await this.server.takeArchive(packed, state.world, options, { keep: this.mine.changed });
      this.set({ turn: state.turn, changed: false });
    } finally {
      await fs.promises.rm(file, { force: true });
    }
  }

  async send(place, turn, by, options, live = false) {
    const { server } = this;
    const { paper, plugin } = server.store.data;
    const file = path.join(server.dataDir, 'download', `share-${server.id}.zip`);
    try {
      const { size, sha256 } = await archive.pack(server.store.serverDir, file, { live, ...options('pack') });
      if (live) server.saveOn();
      const ref = await place.put(file, turn, options('send'));
      return { ref, size, sha256, minecraft: paper.version, plugin, by, at: Date.now() };
    } finally {
      await fs.promises.rm(file, { force: true });
    }
  }

  /** Puts the world into the shared place. `live`: while the server runs, and the turn stays here. */
  async finish(options, { live = false } = {}) {
    if (!this.mine?.nonce) return false;
    this.watch();
    try {
      return await this.giveWorld(options, live);
    } catch (error) {
      if (!live) this.rest(); // the others may go on when this stays so
      throw error;
    }
  }

  async giveWorld(options, live) {
    const place = this.place();
    const ours = async () => {
      this.state = await this.readFrom(place);
      return this.state.holder?.nonce === this.mine.nonce;
    };
    if (!(await ours())) return this.lost();
    const turn = this.state.turn + 1;
    const world = await this.send(place, turn, this.mine.me, options, live);
    await this.rest();
    if (!this.mine.nonce) return false; // lost, and told already
    if (!(await ours())) return this.lost();
    this.state = { ...this.state, turn, world, holder: live ? { ...this.state.holder, seen: Date.now() } : null };
    await place.write(this.state);
    this.problem = null;
    this.set({ turn, nonce: live ? this.mine.nonce : null, changed: live });
    if (live) this.watch();
    return true;
  }

  lost() {
    clearInterval(this.timer);
    const name = this.state?.holder?.name || this.state?.world.by || 'Somebody else';
    this.set({ nonce: null });
    this.server.notice('error', `${name} went on with this server meanwhile, so what happened here since then was not shared. It is still on this computer: see the Share page.`);
    return false;
  }

  /** Gives the turn back without a new world, because the server did not run. */
  async release() {
    await this.rest();
    if (!this.mine?.nonce) return;
    try {
      const place = this.place();
      const state = await this.readFrom(place);
      if (state.holder?.nonce === this.mine.nonce) {
        this.state = { ...state, holder: null };
        await place.write(this.state);
      }
      this.set({ nonce: null });
    } catch (error) {
      this.problem = error.message;
      this.server.changed();
    }
  }

  // ---- while the server is on ----------------------------------------------------------------------

  watch() {
    this.rest();
    if (!this.mine) return;
    this.timer = setInterval(() => { this.work = this.sign(); }, LOOK_MS);
    this.timer.unref();
  }

  /** Stops the signs of life, so that none of them crosses what is written next. */
  rest() {
    clearInterval(this.timer);
    return this.work;
  }

  async sign() {
    if (!this.mine?.nonce) return;
    try {
      const place = this.place();
      const state = await this.readFrom(place);
      this.state = state;
      this.problem = null;
      if (state.holder?.nonce !== this.mine.nonce) this.lost();
      else if (Date.now() - state.holder.seen > SIGN_MS || state.holder.address !== this.address()) await place.write({ ...state, holder: { ...state.holder, seen: Date.now(), address: this.address() } });
    } catch (error) {
      this.problem = error.message; // no connection for a moment; the next one tells
    }
    this.server.changed();
  }
}

const INVITE = /^CUBORA-DRIVE-([\w-]{10,})$/;
const inviteCode = (file) => `CUBORA-DRIVE-${file}`;

/** The file behind the code a friend sent. */
function fileOf(code) {
  const match = INVITE.exec(String(code).trim());
  if (!match) throw new UserError('This is not an invitation code. It starts with CUBORA-DRIVE-.');
  return match[1];
}

module.exports = { Turns, check, cleanName, fileOf, inviteCode };
