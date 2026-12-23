'use strict';

const fs = require('node:fs');
const path = require('node:path');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');
const { run, TAR } = require('./run');

const EXE = process.platform === 'win32' ? 'java.exe' : 'java';
const OS = { win32: 'windows', darwin: 'mac', linux: 'linux' }[process.platform];
const ARCH = { x64: 'x64', arm64: 'aarch64' }[process.arch];

/** "21.0.3" -> 21, "1.8.0_392" -> 8, anything else -> 0. */
function majorVersion(output) {
  const match = /version "(\d+)(?:\.(\d+))?/.exec(output);
  if (!match) return 0;
  return match[1] === '1' ? Number(match[2]) : Number(match[1]);
}

async function versionOf(java) {
  try {
    const { stderr, stdout } = await run(java, ['-version'], { timeout: 20_000 });
    return majorVersion(stderr + stdout);
  } catch {
    return 0;
  }
}

/** The java program inside an unpacked archive: a "jdk-..." folder, and on macOS Contents/Home inside that. */
function findIn(folder) {
  let entries;
  try {
    entries = fs.readdirSync(folder, { withFileTypes: true });
  } catch {
    return null;
  }
  for (const entry of entries) {
    if (!entry.isDirectory()) continue;
    for (const inner of ['bin', path.join('Contents', 'Home', 'bin')]) {
      const java = path.join(folder, entry.name, inner, EXE);
      if (fs.existsSync(java)) return java;
    }
  }
  return null;
}

/**
 * A Java that is new enough for this Paper version. Uses the launcher's own copy, then one the computer already has,
 * and otherwise downloads Eclipse Temurin into the launcher's folder. The system's Java is never changed.
 */
async function ensureJava(minimum, javaDir, { onProgress = () => {}, signal } = {}) {
  const folder = path.join(javaDir, String(minimum));
  const own = findIn(folder);
  if (own && (await versionOf(own)) >= minimum) return own;

  // Without a Java, the "java" of macOS opens a window that asks to install one, so it is not tried there.
  const candidates = [process.env.JAVA_HOME && path.join(process.env.JAVA_HOME, 'bin', EXE), process.platform !== 'darwin' && EXE].filter(Boolean);
  // Only the exact version: Paper 1.20 is not made for the newest Java.
  for (const java of candidates) if ((await versionOf(java)) === minimum) return java;

  if (!OS || !ARCH) throw new UserError(`There is no Java download for this computer. Install Java ${minimum} yourself and try again.`);
  const list = await getJson(`${sources.java}/assets/latest/${minimum}/hotspot?architecture=${ARCH}&image_type=jre&os=${OS}&vendor=eclipse`);
  const file = list?.[0]?.binary?.package;
  if (!file?.link || !file.checksum) throw new UserError(`No Java ${minimum} was found for this computer. Install it yourself and try again.`);

  const archive = path.join(javaDir, path.basename(file.name));
  await download(file.link, archive, { sha256: file.checksum, size: file.size, onProgress, signal });
  const fresh = `${folder}.new`;
  await fs.promises.rm(fresh, { recursive: true, force: true });
  await fs.promises.mkdir(fresh, { recursive: true });
  try {
    await run(TAR, ['-xf', archive, '-C', fresh]);
    await fs.promises.rm(folder, { recursive: true, force: true });
    await fs.promises.rename(fresh, folder);
  } catch (error) {
    throw new UserError('Java could not be unpacked. Check that the disk has free space and try again.', { cause: error });
  } finally {
    await fs.promises.rm(archive, { force: true });
    await fs.promises.rm(fresh, { recursive: true, force: true });
  }
  const java = findIn(folder);
  if (!java || (await versionOf(java)) < minimum) throw new UserError('The downloaded Java does not run on this computer.');
  return java;
}

module.exports = { ensureJava, findIn, majorVersion };
