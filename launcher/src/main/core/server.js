'use strict';

const { spawn } = require('node:child_process');
const { EventEmitter } = require('node:events');
const net = require('node:net');
const { UserError } = require('./net');

const KEPT_LINES = 3000;
const STUCK_AFTER_MS = 90_000;
const NAME = '[A-Za-z0-9_.]{1,20}';
const INFO = /^\[[\d:]+ INFO\]: (.*)$/;
/* Cubora says that somebody wants to record a sound. From the start of the line, so that chat can't ask. */
const RECORD = /^\[Cubora\] Cubora sounds record: \w{1,16} ([a-z0-9_.-]*)$/;
const JOINED = new RegExp(`^(${NAME})\\[/[^\\]]+\\] logged in with entity id `);
const LEFT = new RegExp(`^(${NAME}) lost connection: `);

// eslint-disable-next-line no-control-regex
const clean = (line) => line.replace(/\u001b\[[0-9;?]*[A-Za-z]|\u001b\][^\u0007]*\u0007|[\u0000-\u0008\u000b-\u001f\u007f]/g, '').replace(/^(?:> ?)+/, '');

/** Resolves when nothing listens on the port yet. */
function portIsFree(port) {
  return new Promise((resolve) => {
    const probe = net.createServer();
    probe.once('error', (error) => resolve(error.code !== 'EADDRINUSE'));
    probe.listen(port, () => probe.close(() => resolve(true)));
  });
}

/**
 * One Paper process. Emits "state", "players", "line" and "exit" ({ code, expected, uptimeMs }).
 * States: stopped, starting, running, stopping.
 */
class Server extends EventEmitter {
  constructor() {
    super();
    this.state = 'stopped';
    this.players = new Map();
    this.lines = [];
    this.startedAt = 0;
    this.stuck = false;
    this.child = null;
    this.capture = null;
    this.queue = Promise.resolve();
  }

  get pid() {
    return this.child?.pid ?? null;
  }

  setState(state) {
    this.state = state;
    this.emit('state', state);
  }

  start({ java, args, cwd, env }) {
    if (this.child) throw new UserError('The server is already on.');
    this.players.clear();
    this.stuck = false;
    this.expected = false;
    this.startedAt = Date.now();
    const child = spawn(java, args, { cwd, env, windowsHide: true, stdio: ['pipe', 'pipe', 'pipe'] });
    this.child = child;
    child.stdin.on('error', () => {}); // the process went away while we wrote; "close" tells the rest
    this.read(child.stdout);
    this.read(child.stderr);
    child.once('error', (error) => this.add(`[Launcher] Java could not be started: ${error.message}`));
    child.once('close', (code) => {
      clearTimeout(this.stuckTimer);
      this.child = null;
      this.players.clear();
      this.capture?.finish();
      const result = { code, expected: this.expected, uptimeMs: Date.now() - this.startedAt, ready: this.ready };
      this.ready = false;
      this.setState('stopped');
      this.emit('exit', result);
    });
    this.setState('starting');
  }

  read(stream) {
    let rest = '';
    stream.setEncoding('utf8');
    stream.on('data', (text) => {
      const parts = (rest + text).split(/\r?\n/);
      rest = parts.pop();
      for (const part of parts) this.handle(clean(part));
    });
    stream.on('end', () => rest && this.handle(clean(rest)));
  }

  handle(line) {
    if (!line.trim()) return;
    // Minecraft 26 puts "System chat: " before what a command answers.
    const text = INFO.exec(line)?.[1].replace(/^System chat: /, '');
    if (text !== undefined) {
      if (this.capture?.take(text)) return;
      this.notice(text);
    }
    this.add(line);
  }

  notice(text) {
    if (this.state === 'starting' && /^Done \([\d.,]+s\)! For help/.test(text)) {
      this.ready = true;
      this.setState('running');
    } else if (this.state === 'running' && (text === 'Stopping server' || text === 'Stopping the server')) {
      this.expected = true; // /stop typed in the game, on Discord or here
      this.setState('stopping');
    }
    const record = RECORD.exec(text);
    if (record) this.emit('record', record[1]);
    let match = JOINED.exec(text);
    if (match) {
      this.players.set(match[1], { name: match[1], since: Date.now() });
      this.emit('players');
      return;
    }
    match = LEFT.exec(text);
    if (match && this.players.delete(match[1])) this.emit('players');
  }

  add(line) {
    this.lines.push(line);
    if (this.lines.length > KEPT_LINES) this.lines.splice(0, this.lines.length - KEPT_LINES);
    this.emit('line', line);
  }

  /** Types one line into the console. */
  command(line) {
    if (!this.child || this.state === 'starting') throw new UserError('Start the server first.');
    const text = String(line).replace(/[\r\n\u0000]+/g, ' ').trim();
    if (text) this.child.stdin.write(`${text}\n`);
  }

  /**
   * Types lines and collects what comes back. `wanted(text)` says which answers belong to it; those are kept out of
   * the console view. Ends once `idleMs` passed without another one.
   */
  ask(commands, wanted, { idleMs = 700, firstMs = 10_000 } = {}) {
    const next = this.queue.then(() => new Promise((resolve, reject) => {
      const lines = [];
      let timer;
      const finish = () => {
        clearTimeout(timer);
        this.capture = null;
        resolve(lines);
      };
      this.capture = {
        finish,
        take: (text) => {
          if (!wanted(text)) return false;
          lines.push(text);
          clearTimeout(timer);
          timer = setTimeout(finish, idleMs);
          return true;
        },
      };
      timer = setTimeout(finish, firstMs);
      try {
        for (const command of commands) this.command(command);
      } catch (error) {
        finish();
        reject(error);
      }
    }));
    this.queue = next.catch(() => {});
    return next;
  }

  /** Asks the server to save and stop. Resolves when the process is gone. */
  stop() {
    if (!this.child) return Promise.resolve();
    const gone = new Promise((resolve) => this.once('exit', resolve));
    if (!this.expected) {
      this.expected = true;
      if (this.state === 'starting') this.child.stdin.write('stop\n');
      else if (this.state === 'running') this.command('stop');
      this.setState('stopping');
      this.stuckTimer = setTimeout(() => {
        this.stuck = true;
        this.emit('state', this.state);
      }, STUCK_AFTER_MS);
    }
    return gone;
  }

  /** The last resort: ends the process at once, without saving. */
  kill() {
    this.expected = true;
    this.child?.kill('SIGKILL');
  }
}

module.exports = { Server, clean, portIsFree };
