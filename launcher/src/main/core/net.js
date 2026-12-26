'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const USER_AGENT = 'Cubora-Launcher (https://github.com/botikaolife/cubora)';
const STALL_MS = 60_000;

// main.js replaces this with Electron's fetch, which follows the computer's proxy settings.
let fetchImpl = (...args) => fetch(...args);

function useFetch(impl) {
  fetchImpl = impl;
}

/** An error whose message can be shown to the user as it is. */
class UserError extends Error {}

async function request(url, options = {}) {
  let response;
  try {
    response = await fetchImpl(url, { ...options, headers: { 'User-Agent': USER_AGENT, ...options.headers } });
  } catch (error) {
    if (options.signal?.aborted && options.signal.reason?.name !== 'TimeoutError') throw new UserError('Cancelled.');
    throw new UserError(`Could not reach ${new URL(url).host}. Check your internet connection and try again.`, { cause: error });
  }
  return response;
}

async function getJson(url, options = {}) {
  const response = await request(url, { signal: AbortSignal.timeout(30_000), ...options });
  if (!response.ok) {
    const error = new UserError(`${new URL(url).host} answered with an error (${response.status}). Try again in a few minutes.`);
    error.status = response.status;
    throw error;
  }
  return response.json();
}

async function checksum(file, algorithm) {
  const hash = crypto.createHash(algorithm);
  for await (const chunk of fs.createReadStream(file)) hash.update(chunk);
  return hash.digest('hex');
}

const sha256 = (file) => checksum(file, 'sha256');

async function matches(file, algorithm, expected) {
  try {
    return (await checksum(file, algorithm)) === expected.toLowerCase();
  } catch {
    return false;
  }
}

/**
 * Downloads to `file`, which only ever holds a complete download with the right checksum.
 * A file that is already there and correct is kept.
 */
async function download(url, file, { sha256: short, sha512: long, size = 0, onProgress = () => {}, signal, headers } = {}) {
  const [algorithm, expected] = long ? ['sha512', long] : ['sha256', short];
  if (!new RegExp(`^[0-9a-f]{${long ? 128 : 64}}$`, 'i').test(expected || '')) throw new UserError(`No checksum was given for ${path.basename(file)}, so it was not downloaded.`);
  if (await matches(file, algorithm, expected)) return file;
  await fs.promises.mkdir(path.dirname(file), { recursive: true });

  const stall = new AbortController();
  let timer = setTimeout(() => stall.abort(), STALL_MS);
  const stop = signal ? AbortSignal.any([signal, stall.signal]) : stall.signal;
  const part = `${file}.part`;
  const hash = crypto.createHash(algorithm);
  let done = 0;
  let out;
  try {
    const response = await request(url, { signal: stop, headers });
    if (!response.ok) throw new UserError(`The download of ${path.basename(file)} failed (${response.status}). Try again in a few minutes.`);
    const total = Number(response.headers.get('content-length')) || size;
    out = await fs.promises.open(part, 'w');
    for await (const chunk of response.body) {
      clearTimeout(timer);
      timer = setTimeout(() => stall.abort(), STALL_MS);
      hash.update(chunk);
      await out.writeFile(chunk);
      done += chunk.length;
      onProgress(done, total);
    }
    await out.close();
    out = null;
    if (hash.digest('hex') !== expected.toLowerCase()) {
      throw new UserError(`${path.basename(file)} did not arrive intact, so it was thrown away. Try again.`);
    }
    await fs.promises.rename(part, file);
    return file;
  } catch (error) {
    if (signal?.aborted) throw new UserError('Cancelled.');
    if (stall.signal.aborted) throw new UserError('The download stopped moving. Check your internet connection and try again.');
    if (error.code === 'ENOSPC') throw new UserError('The disk is full. Free some space and try again.');
    if (error instanceof UserError || error.code) throw error;
    throw new UserError('The download was interrupted. Check your internet connection and try again.', { cause: error });
  } finally {
    clearTimeout(timer);
    if (out) await out.close().catch(() => {});
    await fs.promises.rm(part, { force: true }).catch(() => {});
  }
}

module.exports = { UserError, download, getJson, request, sha256, useFetch };
