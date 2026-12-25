'use strict';

const { spawn } = require('node:child_process');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const path = require('node:path');
const sources = require('./sources');
const { UserError, download, request } = require('./net');
const { run, TAR } = require('./run');

/*
 * playit.gg carries players to a server at home without router settings. This file talks to it: its web API, and its
 * own open source program (github.com/playit-cloud/playit-agent), which the launcher downloads and runs. To move to a
 * newer version of the program, change VERSION and the checksums.
 */
const VERSION = '2.1.1';
const IPC_VERSION = 3;
const PROGRAMS = {
  'win32-x64': { file: 'playitd-windows-x86_64-signed.exe', sha256: '7b39d362b045b929e93c52a389172bfc0f323c4e0578255854391a9478d0b636' },
  'linux-x64': { file: 'playit-linux-amd64', sha256: 'b7ec3d5894257881b47b0955f67c5e23961338c934e5fdbbabfe44ad9330eb09' },
  'linux-arm64': { file: 'playit-linux-aarch64', sha256: '99e3ad83e8c84976be530cd16f08edf952319cb4f3a3e84d2a2117e689c6373f' },
  darwin: { file: 'playit-macos-universal.tar.gz', sha256: '14191c18c754abd67c5ab3cfa25215f8a1c0d847c9e6cfdb6ff65cc97d557e01', inside: 'playit-macos-universal/playitd' },
};

const FULL = 'Your playit.gg account is full. A free account has room for 4 addresses, and old ones count too. Delete one you do not need.';
const TEXTS = {
  RequiresVerifiedAccount: 'playit.gg wants you to confirm your email address first. Open the mail they sent you, then try again.',
  EmailMustBeVerified: 'playit.gg wants you to confirm your email address first. Open the mail they sent you, then try again.',
  GuestAccountNotAllowed: 'playit.gg does not do this for guests. Make a free account there first.',
  AccountTunnelLimitReached: FULL,
  AccountUnassignedTunnelLimitReached: FULL,
  AccountPortLimitReached: FULL,
  RequiresPlayitPremium: FULL,
  RanOutOfPorts: 'playit.gg has no free address right now. The launcher tries again by itself.',
  NoPortsAvailableOnIp: 'playit.gg has no free address right now. The launcher tries again by itself.',
  TunnelNotFound: 'This address is not at playit.gg any more. The launcher makes a new one.',
  AgentVersionTooOld: 'playit.gg needs a newer version of its program. Update the launcher.',
};
// The computer was removed from the account, or the account is gone.
const SIGNED_OUT = ['InvalidAgentKey', 'NoLongerValid', 'AccountDoesNotExist', 'AuthRequired'];

/** The account has no room for one more. */
const isLimit = (code) => /LimitReached$|^RequiresPlayitPremium$/.test(code || '');

/** An answer of playit.gg that is a no. `code` is its own name for the reason. */
class PlayitError extends UserError {
  constructor(code) {
    super(TEXTS[code] || `playit.gg refused this (${code}). Try again in a few minutes.`);
    this.code = code;
    this.signedOut = SIGNED_OUT.includes(code);
  }
}

/** One question to the web API. Every answer has the form { status: success|fail|error, data }. */
async function api(where, body = {}, secret = null) {
  const response = await request(`${sources.playitApi}${where}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(secret && { Authorization: `Agent-Key ${secret}` }) },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(20_000),
  });
  let answer = null;
  try {
    answer = JSON.parse(await response.text());
  } catch { /* not from the API itself */ }
  if (answer?.status === 'success') return answer.data;
  const reason = answer?.status === 'error' ? answer.data?.message : answer?.data;
  if (typeof reason === 'string' && /^\w+$/.test(reason)) throw new PlayitError(reason);
  if (response.status === 401) throw new PlayitError('InvalidAgentKey');
  throw new UserError(`playit.gg answered with an error (${response.status}). Try again in a few minutes.`);
}

/** Downloads the program once. Resolves with { file, args }, ready to run. */
async function ensureProgram(folder, options = {}) {
  const wanted = PROGRAMS[`${process.platform}-${process.arch}`] || PROGRAMS[process.platform];
  if (!wanted) throw new UserError('playit.gg has no program for this kind of computer.');
  const target = path.join(folder, `${VERSION}-${wanted.file}`);
  // A damaged or changed file does not match its checksum and is downloaded again.
  await download(`${sources.playitProgram}/v${VERSION}/${wanted.file}`, target, { sha256: wanted.sha256, ...options });
  if (!wanted.inside) {
    if (process.platform !== 'win32') await fs.promises.chmod(target, 0o700);
    return { file: target, args: [] };
  }
  await run(TAR, ['-xf', target, '-C', folder]);
  return { file: path.join(folder, wanted.inside), args: [] };
}

/**
 * The running program. Talks JSON lines over its input and output, as described in its README under "Running playitd
 * from another program", and ends by itself when the launcher is gone. Emits "lifecycle" ({ state, data }) and "exit".
 */
class Daemon extends EventEmitter {
  constructor({ file, args }, folder, secretFile) {
    super();
    this.lifecycle = { state: 'starting' };
    this.child = spawn(file, [...args, '--ipc', 'stdio', '--secret-path', secretFile], {
      cwd: folder, env: { ...process.env, API_BASE: sources.playitApi }, windowsHide: true, stdio: ['pipe', 'pipe', 'ignore'],
    });
    this.gone = new Promise((resolve) => {
      const finish = () => {
        if (!this.child) return;
        this.child = null;
        this.emit('exit');
        resolve();
      };
      this.child.once('error', finish);
      this.child.once('close', finish);
    });
    this.child.stdin.on('error', () => {}); // it went away while we wrote; "close" tells the rest
    let rest = '';
    this.child.stdout.setEncoding('utf8');
    this.child.stdout.on('data', (text) => {
      const lines = (rest + text).split('\n');
      rest = lines.pop();
      for (const line of lines) this.read(line);
    });
    this.child.stdin.write(`${JSON.stringify({ ipc_version: IPC_VERSION, request_id: 1, request: { type: 'subscribe' } })}\n`);
  }

  read(line) {
    let message;
    try {
      message = JSON.parse(line);
    } catch {
      return;
    }
    const { event, response } = message.data || {};
    const lifecycle = event?.type === 'lifecycle' ? event.data : response?.type === 'subscribe' ? response.data?.snapshot?.lifecycle : null;
    if (!lifecycle?.state) return;
    this.lifecycle = lifecycle;
    this.emit('lifecycle', lifecycle);
  }

  /** Resolves once it is connected to playit.gg. */
  connected(ms) {
    return new Promise((resolve, reject) => {
      const finish = (error) => {
        clearTimeout(timer);
        this.off('lifecycle', look);
        this.off('exit', closed);
        if (error) reject(error);
        else resolve();
      };
      const look = () => this.lifecycle.state === 'running' && finish();
      const closed = () => finish(new UserError('The playit program closed by itself. A virus scanner may have stopped it.'));
      const timer = setTimeout(() => finish(new UserError('playit.gg could not be reached. Check your internet connection.')), ms);
      this.on('lifecycle', look);
      this.on('exit', closed);
      if (this.child) look();
      else closed();
    });
  }

  async stop() {
    if (!this.child) return;
    this.child.stdin.end();
    const force = setTimeout(() => this.child?.kill('SIGKILL'), 5000);
    await this.gone;
    clearTimeout(force);
  }
}

module.exports = { Daemon, PlayitError, VERSION, api, ensureProgram, isLimit };
