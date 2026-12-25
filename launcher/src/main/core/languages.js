'use strict';

/*
 * The languages the launcher can show: one folder each in the repository's translations/, carried along with the
 * launcher. Adding a language is adding a folder; no code names them.
 */

const fs = require('node:fs');
const path = require('node:path');

const CODE = /^[a-z]{2,3}(_[a-z]{2,4})?$/;
/*
 * The launcher also shows texts that come from the plugin, such as what a setting does. Its own file wins. "all" is the
 * one file a translator can send with every text; the others win over it.
 */
const PARTS = ['all', 'minecraft', 'launcher'];
const LINE = /^\s*("(?:[^"\\]|\\.)*")\s*:\s*("(?:[^"\\]|\\.)*")\s*(#.*)?$/;

/* Installed, the folder lies beside the program's own files; while developing, in the repository. */
const packaged = process.resourcesPath && path.join(process.resourcesPath, 'translations');
const folder = packaged && fs.existsSync(packaged) ? packaged : path.join(__dirname, '..', '..', '..', '..', 'translations');

/** "English": "translation" lines. A line that can't be read is left out, so one typo does not lose a language. */
function parse(text) {
  const out = {};
  for (const line of text.split(/\r?\n/)) {
    const found = LINE.exec(line);
    if (!found) continue;
    try {
      const [from, to] = [JSON.parse(found[1]), JSON.parse(found[2])];
      if (to.trim()) out[from] = to;
    } catch { /* an escape that does not exist */ }
  }
  return out;
}

function read(id, part, root) {
  try {
    return parse(fs.readFileSync(path.join(root, id, `${part}.yml`), 'utf8'));
  } catch {
    return {};
  }
}

/** English first, then every folder by the name it gives itself in "@language". */
function list(root = folder) {
  let ids = [];
  try {
    ids = fs.readdirSync(root).filter((id) => id !== 'en' && CODE.test(id) && fs.statSync(path.join(root, id)).isDirectory());
  } catch { /* no folder: English only */ }
  const others = ids.map((id) => ({ id, name: read(id, 'launcher', root)['@language'] || read(id, 'all', root)['@language'] || id }));
  return [{ id: 'en', name: 'English' }, ...others.sort((a, b) => a.name.localeCompare(b.name))];
}

/** What the language says, by English text. Empty for English. */
function words(id, root = folder) {
  if (id === 'en' || !CODE.test(String(id))) return {};
  return Object.assign({}, ...PARTS.map((part) => read(id, part, root)));
}

module.exports = { list, words, parse, folder };
