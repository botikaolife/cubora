'use strict';

const assert = require('node:assert/strict');
const { test } = require('node:test');
const load = require('../src/main/core/load');

test('the worlds come heaviest first, and half an answer is none', () => {
  const lines = [
    'Cubora load: {"version":1,"count":2}',
    'Cubora load world: {"name":"Lobby","players":0,"chunks":100,"things":0}',
    'Cubora load world: {"name":"Survival","players":2,"chunks":240,"things":20,"busiest":"Anna","near":15}',
  ];
  assert.deepEqual(load.parse(lines).map((one) => [one.name, one.share]), [['Survival', 75], ['Lobby', 25]]);
  assert.equal(load.parse(lines.slice(0, 2)), null);
  assert.equal(load.parse(['Usage: /cubora <reload|check|report|about>']), null);
});
