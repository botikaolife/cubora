'use strict';

/* Puts the app together, for the website and for the Android app: node phone-app/build.js <folder>. Needs `npm ci` in launcher/. */

const fs = require('node:fs');
const path = require('node:path');

const launcher = path.join(__dirname, '..', 'launcher');

function build(target) {
  fs.rmSync(target, { recursive: true, force: true });
  fs.cpSync(path.join(__dirname, 'web'), target, { recursive: true });
  fs.copyFileSync(path.join(launcher, 'node_modules', 'tweetnacl', 'nacl-fast.min.js'), path.join(target, 'nacl.js'));
  fs.copyFileSync(path.join(launcher, 'src', 'renderer', 'logo.svg'), path.join(target, 'logo.svg'));
}

if (require.main === module) {
  if (!process.argv[2]) throw new Error('Say where to put it.');
  build(path.resolve(process.argv[2]));
}

module.exports = { build };
