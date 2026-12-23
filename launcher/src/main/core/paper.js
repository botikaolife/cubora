'use strict';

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

/** Released Minecraft versions MineCord runs on, newest first. */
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

async function installPaper(version, serverDir, options) {
  const [build, info] = await Promise.all([latestBuild(version), getJson(`${sources.paper}/versions/${version}`)]);
  const file = build.downloads['server:default'];
  const jar = path.basename(file.name);
  await download(file.url, path.join(serverDir, jar), { sha256: file.checksums.sha256, size: file.size, ...options });
  return { version, build: build.id, jar, ...javaNeeds(info) };
}

function javaNeeds(info) {
  return { javaMinimum: info.version.java.version.minimum, flags: safeFlags(info.version.java.flags?.recommended) };
}

async function javaMinimum(version) {
  return javaNeeds(await getJson(`${sources.paper}/versions/${version}`)).javaMinimum;
}

module.exports = { OLDEST, compareVersions, installPaper, javaMinimum, latestBuild, listVersions, safeFlags, usable };
