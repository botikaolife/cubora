'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');
const widget = require('../src/main/core/widget');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-widget-test-'));

function server(name, state, root, players = []) {
  return {
    store: { data: { name } },
    server: { state, pid: null, players: new Map(players.map((player) => [player, { name: player }])) },
    port: () => 25570,
    file: (file) => path.join(root, file),
  };
}

const launcher = (opened, all) => ({ opened, installed: () => all });

test('the widget shows the server that is on, and nothing secret', async () => {
  const root = temporary();
  fs.writeFileSync(path.join(root, 'server.properties'), 'max-players=8\nrcon.password=secret\n');
  const off = server('Off one', 'stopped', root);
  const on = server('Friends', 'running', root, ['Anna', 'Ben']);
  const status = await widget.status(launcher(off, [off, on]), 1000);
  assert.equal(status.name, 'Friends');
  assert.deepEqual(status.players, ['Anna', 'Ben']);
  assert.equal(status.max, 8);
  assert.match(status.address, /:25570$/);
  assert.deepEqual(Object.keys(status).sort(), ['address', 'max', 'memory', 'name', 'players', 'state', 'updated']);
  assert.equal((await widget.status(launcher(null, []), 1000)).name, null);
});

test('finds Wallpaper Engine in another Steam library, and Lively in a moved one', async () => {
  const base = temporary();
  const steam = path.join(base, 'Steam');
  const games = path.join(base, 'Games');
  fs.mkdirSync(path.join(steam, 'steamapps'), { recursive: true });
  fs.writeFileSync(path.join(steam, 'steamapps', 'libraryfolders.vdf'), `"libraryfolders" { "1" { "path" "${games.replace(/\\/g, '\\\\')}" } }`);
  fs.mkdirSync(path.join(games, 'steamapps', 'common', 'wallpaper_engine', 'projects'), { recursive: true });
  const local = path.join(base, 'Local');
  const moved = path.join(base, 'My wallpapers');
  fs.mkdirSync(path.join(local, 'Lively Wallpaper'), { recursive: true });
  fs.mkdirSync(path.join(moved, 'wallpapers'), { recursive: true });
  fs.writeFileSync(path.join(local, 'Lively Wallpaper', 'Settings.json'), JSON.stringify({ WallpaperDir: moved }));

  const found = await widget.findPrograms({ platform: 'win32', env: { LOCALAPPDATA: local }, steams: [steam] });
  assert.equal(found.engine, path.join(games, 'steamapps', 'common', 'wallpaper_engine', 'projects', 'myprojects'));
  assert.equal(found.lively, path.join(moved, 'wallpapers'));
  assert.deepEqual(await widget.findPrograms({ platform: 'linux' }), { engine: null, lively: null });
  assert.deepEqual(await widget.findPrograms({ platform: 'win32', env: {}, steams: [base] }), { engine: null, lively: null });
});

test('adds a wallpaper each program can read, writes its status, and removes only its own folder', () => {
  const parent = temporary();
  const engine = widget.install('engine', path.join(parent, 'myprojects'));
  const lively = widget.install('lively', path.join(parent, 'wallpapers'));
  assert.equal(JSON.parse(fs.readFileSync(path.join(engine, 'project.json'), 'utf8')).type, 'web');
  assert.equal(JSON.parse(fs.readFileSync(path.join(lively, 'LivelyInfo.json'), 'utf8')).FileName, 'index.html');
  for (const file of ['index.html', 'widget.js', 'widget.css', 'icon.png']) assert.ok(fs.existsSync(path.join(engine, file)), file);
  const page = fs.readFileSync(path.join(engine, 'index.html'), 'utf8');
  assert.match(page, /class="wallpaper"/);
  assert.doesNotMatch(page, /Content-Security-Policy/);

  widget.writeStatus(engine, { name: '</script>', players: [] });
  const sandbox = { window: {} };
  vm.runInNewContext(fs.readFileSync(path.join(engine, 'status.js'), 'utf8'), sandbox);
  assert.equal(sandbox.window.cuboraStatus.name, '</script>');

  widget.remove(parent);
  assert.ok(fs.existsSync(engine));
  widget.remove(engine);
  assert.ok(!fs.existsSync(engine));
  assert.throws(() => widget.install('engine', null), /not found/);
});
