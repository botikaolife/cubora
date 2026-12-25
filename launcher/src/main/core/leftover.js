'use strict';

/**
 * A helper program can outlive its launcher, when that crashed or was ended by force. The next launcher ends it before
 * it starts its own, so that two of them never answer for the same thing. Only a process that still runs exactly the
 * program that was written down is touched: the number may belong to something else by now.
 */

const { execFile } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const note = (folder) => path.join(folder, 'running.json');

function remember(folder, pid, file) {
  if (!pid) return;
  try {
    fs.writeFileSync(note(folder), JSON.stringify({ pid, file }));
  } catch { /* then it is only not cleaned up after a crash */ }
}

function forget(folder) {
  fs.rmSync(note(folder), { force: true });
}

const say = (file, args) => new Promise((resolve) => { execFile(file, args, { windowsHide: true, timeout: 10_000 }, (error, out) => resolve(error ? '' : String(out))); });

/** The name of the program a process runs, or an empty text. */
async function programOf(pid) {
  if (process.platform === 'win32') return /^"([^"]+)"/.exec((await say('tasklist', ['/FI', `PID eq ${pid}`, '/FO', 'CSV', '/NH'])).trim())?.[1] || '';
  if (process.platform === 'linux') return fs.promises.readlink(`/proc/${pid}/exe`).then((file) => path.basename(file), () => '');
  return path.basename((await say('ps', ['-p', String(pid), '-o', 'comm='])).trim());
}

/** Ends what an earlier launcher left running. Resolves with whether there was something. */
async function end(folder) {
  let old;
  try {
    old = JSON.parse(fs.readFileSync(note(folder), 'utf8'));
  } catch {
    return false;
  }
  forget(folder);
  if (!Number.isInteger(old?.pid) || old.pid < 2 || old.pid === process.pid || typeof old.file !== 'string') return false;
  if ((await programOf(old.pid)).toLowerCase() !== path.basename(old.file).toLowerCase()) return false;
  try {
    process.kill(old.pid);
    return true;
  } catch {
    return false;
  }
}

module.exports = { end, forget, remember };
