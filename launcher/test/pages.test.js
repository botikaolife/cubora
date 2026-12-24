'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');

const renderer = path.join(__dirname, '..', 'src', 'renderer');

// The window's scripts share one namespace, so a second function of the same name silently replaces the first.
test('no two scripts of the window use the same name', () => {
  const scripts = [...fs.readFileSync(path.join(renderer, 'index.html'), 'utf8').matchAll(/<script src="([^"]+)"/g)].map((one) => one[1]);
  assert.ok(scripts.includes('app.js'));
  const seen = new Map();
  for (const script of scripts) {
    for (const [, name] of fs.readFileSync(path.join(renderer, script), 'utf8').matchAll(/^(?:(?:async )?function|const|let|var|class) +([A-Za-z0-9_$]+)/gm)) {
      assert.ok(!seen.has(name), `${name} is in ${seen.get(name)} and in ${script}`);
      seen.set(name, script);
    }
  }
});
