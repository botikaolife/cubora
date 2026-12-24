'use strict';

/** Finds plugins on modrinth.com, a free and open library of plugins and mods. */

const path = require('node:path');
const sources = require('./sources');
const { UserError, download, getJson } = require('./net');

const LOADERS = ['paper', 'spigot', 'bukkit'];
const ID = /^[A-Za-z0-9_-]{1,64}$/;

const query = (values) => Object.entries(values).map(([key, value]) => `${key}=${encodeURIComponent(value)}`).join('&');

async function search(text, minecraft) {
  const facets = [['project_type:plugin'], [`versions:${minecraft}`], LOADERS.map((loader) => `categories:${loader}`)];
  const { hits } = await getJson(`${sources.modrinth}/search?${query({ query: String(text).slice(0, 100), facets: JSON.stringify(facets), limit: 15 })}`);
  return hits.map((hit) => ({ id: hit.project_id, name: hit.title, text: hit.description, downloads: hit.downloads }));
}

/** The newest file of a project for this Minecraft: a finished release when there is one. */
async function newest(id, minecraft) {
  if (!ID.test(id)) throw new UserError('Unknown plugin.');
  const versions = await getJson(`${sources.modrinth}/project/${id}/version?${query({ loaders: JSON.stringify(LOADERS), game_versions: JSON.stringify([minecraft]) })}`);
  const version = versions.find((one) => one.version_type === 'release') || versions[0];
  const file = version?.files.find((one) => one.primary) || version?.files[0];
  if (!file || !/\.jar$/i.test(file.filename)) return null;
  return {
    file: path.basename(file.filename), url: file.url, sha512: file.hashes.sha512, size: file.size,
    needs: version.dependencies.filter((one) => one.dependency_type === 'required' && one.project_id).map((one) => one.project_id),
  };
}

/** Downloads a plugin and what it needs into `folder`. Resolves with the files, the one asked for last. */
async function fetchPlugin(id, minecraft, folder, options, seen = new Set()) {
  if (seen.has(id) || seen.size > 8) return [];
  seen.add(id);
  const found = await newest(id, minecraft);
  if (!found) throw new UserError(`There is no version of this plugin for Minecraft ${minecraft}.`);
  const needed = [];
  for (const one of found.needs) needed.push(...await fetchPlugin(one, minecraft, folder, options, seen));
  const file = path.join(folder, found.file);
  await download(found.url, file, { sha512: found.sha512, size: found.size, ...options });
  return [...needed, file];
}

module.exports = { fetchPlugin, newest, search };
