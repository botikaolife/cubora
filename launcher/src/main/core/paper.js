'use strict';

const fs = require('node:fs');
const path = require('node:path');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');

const OLDEST = '1.20.1';

function compareVersions(a, b) {
  const left = a.split('.').map(Number);
  const right = b.split('.').map(Number);
  for (let i = 0; i < Math.max(left.length, right.length); i++) {
    const difference = (left[i] || 0) - (right[i] || 0);
    if (difference) return Math.sign(difference);
  }
  return 0;
}

/** Released Minecraft versions Cubora runs on, newest first. */
function usable(project) {
  return Object.values(project.versions).flat()
    .filter((version) => /^\d+(\.\d+)+$/.test(version) && compareVersions(version, OLDEST) >= 0)
    .sort((a, b) => compareVersions(b, a));
}

/** The versions to choose from, and the newest one whose Paper is finished. */
async function listVersions() {
  const versions = usable(await getJson(sources.paper));
  const early = [];
  for (const version of versions) {
    const build = await latestBuild(version);
    if (build.channel === 'STABLE' || build.channel === 'RECOMMENDED') return { versions, recommended: version, early };
    early.push(version);
  }
  return { versions, recommended: versions[0], early };
}

async function latestBuild(version) {
  if (!/^\d+(\.\d+)+$/.test(version)) throw new UserError('That is not a Minecraft version.');
  return getJson(`${sources.paper}/versions/${version}/builds/latest`);
}

/** Only options that tune Java. Memory is ours to set, and touching all of it at once would freeze a home computer. */
function safeFlags(flags) {
  return (flags || []).filter((flag) => /^-XX:[+-]?[A-Za-z0-9]+(=[A-Za-z0-9]+)?$/.test(flag) && flag !== '-XX:+AlwaysPreTouch');
}

/** Folders Paper fills at its first start. It checks each file it finds there by checksum, so a copy is safe. */
const PREPARED = ['cache', 'libraries', 'versions'];

/**
 * `cache` is a folder all servers share: a Paper that was downloaded once is not downloaded again. It is checked against
 * the checksum again each time.
 */
async function installPaper(version, serverDir, { cache, ...options }) {
  const [build, info] = await Promise.all([latestBuild(version), getJson(`${sources.paper}/versions/${version}`)]);
  const file = build.downloads['server:default'];
  const jar = path.basename(file.name);
  const target = path.join(serverDir, jar);
  const check = { sha256: file.checksums.sha256, size: file.size, ...options };
  if (cache) {
    await download(file.url, path.join(cache, jar), check);
    await fs.promises.mkdir(serverDir, { recursive: true });
    await fs.promises.copyFile(path.join(cache, jar), target);
    await usePrepared(serverDir, cache, jar).catch(() => {}); // Paper does it itself then
  } else {
    await download(file.url, target, check);
  }
  return { version, build: build.id, jar, ...javaNeeds(info) };
}

async function usePrepared(serverDir, cache, jar) {
  const kept = path.join(cache, `${jar}.files`);
  for (const name of PREPARED) {
    if (fs.existsSync(path.join(kept, name))) await fs.promises.cp(path.join(kept, name), path.join(serverDir, name), { recursive: true, force: false });
  }
}

/** Keeps what Paper made at a start that worked, once for each download. */
async function keepPrepared(serverDir, cache, jar) {
  const kept = path.join(cache, `${jar}.files`);
  if (!fs.existsSync(path.join(cache, jar)) || fs.existsSync(kept)) return;
  const fresh = `${kept}.new`;
  await fs.promises.rm(fresh, { recursive: true, force: true });
  for (const name of PREPARED) {
    if (fs.existsSync(path.join(serverDir, name))) await fs.promises.cp(path.join(serverDir, name), path.join(fresh, name), { recursive: true });
  }
  if (fs.existsSync(fresh)) await fs.promises.rename(fresh, kept);
}

function javaNeeds(info) {
  return { javaMinimum: info.version.java.version.minimum, flags: safeFlags(info.version.java.flags?.recommended) };
}

async function javaMinimum(version) {
  return javaNeeds(await getJson(`${sources.paper}/versions/${version}`)).javaMinimum;
}

module.exports = { OLDEST, compareVersions, installPaper, javaMinimum, keepPrepared, latestBuild, listVersions, safeFlags, usable };
