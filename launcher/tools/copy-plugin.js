'use strict';

// Puts the built Cubora plugin where the launcher packs it: node tools/copy-plugin.js [path to minecord.jar]
const fs = require('node:fs');
const path = require('node:path');

const source = path.resolve(process.argv[2] || path.join(__dirname, '..', '..', 'plugin', 'target', 'minecord.jar'));
const target = path.join(__dirname, '..', 'resources', 'minecord.jar');
if (!fs.existsSync(source)) {
  console.error(`${source} is missing. Build the plugin first: cd plugin && mvn -B -q verify`);
  process.exit(1);
}
fs.mkdirSync(path.dirname(target), { recursive: true });
fs.copyFileSync(source, target);
// Sign in with Google is only offered by a build that has these two (docs/LAUNCHER.md, "Google sign-in").
const { GOOGLE_CLIENT_ID: id = '', GOOGLE_CLIENT_SECRET: secret = '' } = process.env;
fs.writeFileSync(path.join(__dirname, '..', 'resources', 'google.json'), JSON.stringify({ id, secret }));
console.log(`Packed ${source}`);
