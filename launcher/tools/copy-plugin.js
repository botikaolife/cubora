'use strict';

// Puts the built Cubora plugin where the launcher packs it: node tools/copy-plugin.js [path to cubora.jar]
const fs = require('node:fs');
const path = require('node:path');

const source = path.resolve(process.argv[2] || path.join(__dirname, '..', '..', 'plugin', 'target', 'cubora.jar'));
const target = path.join(__dirname, '..', 'resources', 'cubora.jar');
if (!fs.existsSync(source)) {
  console.error(`${source} is missing. Build the plugin first: cd plugin && mvn -B -q verify`);
  process.exit(1);
}
fs.mkdirSync(path.dirname(target), { recursive: true });
fs.copyFileSync(source, target);
// Sign in with Google is only offered by a build that has these two (docs/LAUNCHER.md, "Google sign-in").
const [id, secret] = [process.env.GOOGLE_CLIENT_ID, process.env.GOOGLE_CLIENT_SECRET].map((value) => (value || '').trim());
// A mixed-up or half-copied pair would only show when somebody tries to sign in.
const suffix = '.apps.googleusercontent.com';
if ((id || secret) && !(id.endsWith(suffix) && !/\s/.test(id) && /^\S{10,}$/.test(secret) && !secret.endsWith(suffix))) {
  const what = !id ? 'GOOGLE_CLIENT_ID is missing' : !secret ? 'GOOGLE_CLIENT_SECRET is missing' : 'GOOGLE_CLIENT_ID or GOOGLE_CLIENT_SECRET does not look right';
  if (process.env.GITHUB_ACTIONS) console.log(`::error::Google sign-in: ${what}`);
  throw new Error(what);
}
if (process.env.GITHUB_ACTIONS) console.log(`::notice::Google sign-in: ${id ? 'included' : 'left out, no client is set'}`);
fs.writeFileSync(path.join(__dirname, '..', 'resources', 'google.json'), JSON.stringify({ id, secret }));
console.log(`Packed ${source}`);
