'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');
const vm = require('node:vm');

const renderer = path.join(__dirname, '..', 'src', 'renderer');
const read = (file) => fs.readFileSync(path.join(renderer, file), 'utf8');

/** tour.js with the rest of the window faked. */
function tour() {
  const saved = new Map();
  const unfolded = new Set();
  const app = { page: 'home', state: { open: 'a' } };
  const context = vm.createContext({
    app, unfolded, PAGES: {},
    localStorage: { getItem: (key) => saved.get(key) ?? null, setItem: (key, value) => saved.set(key, value) },
    foldMenu: (group, open) => (open ? unfolded.add(group) : unfolded.delete(group)),
    go: (page) => { app.page = page; },
    render: () => {},
    $: () => null,
    h: (tag, ...rest) => ({ tag, rest }),
  });
  vm.runInContext(`${read('pages/tour.js')}\nglobalThis.exported = { TOUR, showStop, startTour, endTour, offerTour, tourState, tourStop, tourBar };`, context);
  // Every page of the menu, as app.js lists them.
  for (const [, id, rest] of read('app.js').matchAll(/^ {2}(\w+): \{ draw: \w+(.*)$/gm)) {
    context.PAGES[id] = { name: /name: '([^']+)'/.exec(rest)?.[1], group: /group: '(\w+)'/.exec(rest)?.[1], under: /under: '/.test(rest) };
  }
  return { ...context.exported, app, unfolded, pages: context.PAGES };
}

test('the tour is short and stops only at pages of the menu, once each', () => {
  const { TOUR, pages } = tour();
  const menu = Object.entries(pages).filter(([, page]) => page.name && !page.under).map(([id]) => id);
  const stops = Array.from(TOUR, ([page]) => page);
  assert.ok(stops.length <= 6 && new Set(stops).size === stops.length);
  assert.deepEqual(stops.filter((page) => !menu.includes(page)), []);
  assert.equal(stops[0], 'home');
});

test('the tour unfolds the part it is in, closes it again, and keeps its place', () => {
  const { TOUR, showStop, endTour, tourState, tourStop, unfolded, app } = tour();
  showStop(TOUR.findIndex(([page]) => page === 'discord'));
  assert.equal(app.page, 'discord');
  assert.deepEqual([...unfolded], ['game']);
  showStop(TOUR.findIndex(([page]) => page === 'join'));
  assert.deepEqual([...unfolded], ['friends']);
  assert.equal(tourStop(), 'join');
  app.page = 'home'; // somewhere else, or another server
  assert.equal(tourState().at, TOUR.findIndex(([page]) => page === 'join'));
  endTour();
  assert.deepEqual([...unfolded], []);
  assert.equal(tourStop(), null);
});

test('a part somebody had open stays open, and the tour is only offered once', () => {
  const { showStop, endTour, offerTour, tourState, tourBar, unfolded } = tour();
  offerTour();
  assert.equal(tourState().status, 'offered');
  assert.ok(tourBar());
  unfolded.add('game');
  showStop(1);
  endTour();
  assert.deepEqual([...unfolded], ['game']);
  offerTour();
  assert.equal(tourState().status, 'over');
  assert.equal(tourBar(), null);
});
