'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');

const src = path.join(__dirname, '..', 'src');

// The window's scripts share one namespace, so a second function of the same name silently replaces the first.
function noNameTwice(page) {
  const scripts = [...fs.readFileSync(path.join(src, page), 'utf8').matchAll(/<script src="([^"]+)"/g)].map((one) => one[1]).filter((one) => one !== '/nacl.js');
  assert.ok(scripts.some((one) => one.endsWith('app.js')));
  const seen = new Map();
  for (const script of scripts) {
    for (const [, name] of fs.readFileSync(path.join(src, script.startsWith('/phone/') ? '' : 'renderer', script), 'utf8').matchAll(/^(?:(?:async )?function|const|let|var|class) +([A-Za-z0-9_$]+)/gm)) {
      assert.ok(!seen.has(name), `${name} is in ${seen.get(name)} and in ${script}`);
      seen.set(name, script);
    }
  }
}

test('no two scripts of the window use the same name', () => noNameTwice('renderer/index.html'));
test('nor two scripts of the phone', () => noNameTwice('phone/index.html'));
