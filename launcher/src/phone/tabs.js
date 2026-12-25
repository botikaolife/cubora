'use strict';

/* The other tabs, in big buttons: the world, the players, and the way to everything else. */

const RULES = {
  alwaysDay: ['☀️', 'Always day'], sameWeather: ['🌤️', 'Always clear weather'], keepInventory: ['🎒', 'Keep items on death'], pvp: ['⚔️', 'Players can hurt each other'],
  noGriefing: ['🧱', 'Mobs do not damage blocks'], mobSpawning: ['🐄', 'Animals and monsters appear'], fallDamage: ['🪂', 'Falling hurts'], healing: ['💗', 'Health comes back by itself'],
  quickRespawn: ['⏩', 'Respawn at once'], phantoms: ['🦇', 'Phantoms'], advancements: ['🏆', 'Tell everyone about advancements'],
};

/* The rules of a world of Cubora. One that is not here gets a box. */
const WORLD_ICONS = { pvp: '⚔️', 'keep-inventory': '🎒', 'always-day': '☀️', 'clear-weather': '🌤️', monsters: '🧟', 'mob-damage': '🧱', 'fall-damage': '🪂' };

const offHint = () => h('p.hint', app.state.server.state === 'stopped' ? 'Start the server to change this.' : 'One moment…');

function worldTab() {
  const { worlds, rules, settings } = app.state;
  if (!running()) return h('section', h('h1', 'World'), offHint());
  const all = worlds?.list.filter((one) => !one.removed) || [];
  const world = all.find((one) => one.id === app.values.world) || all[0];
  const sky = (action, icon, name, colour) => tile({ id: `sky-${action}`, icon, name, colour, onclick: async (event) => {
    if (await act(event, async () => { await call('world', action, world?.id); return true; })) buzz(20);
  } });
  const change = async (event, ...request) => {
    if (await act(event, async () => { await call(...request); return true; })) buzz(20);
  };
  const switchTile = (id, icon, name, on, ...request) => tile({ id, icon, name, on, note: on ? 'On' : 'Off', onclick: (event) => change(event, ...request, !on) });
  const difficulty = (value, set) => h('div.levels', { role: 'group', 'aria-label': 'Difficulty' }, ['peaceful', 'easy', 'normal', 'hard'].map((one) => h('button', {
    id: `difficulty-${one}`, 'aria-pressed': String(one === value), onclick: (event) => set(event, one),
  }, one[0].toUpperCase() + one.slice(1))));
  const level = world?.rules.find((rule) => rule.id === 'difficulty');
  return h('section',
    h('h1', 'World'),
    all.length > 1 && h('div.chips', all.map((one) => h('button', { id: `world-${one.id}`, 'aria-pressed': String(one === world), onclick: () => { app.values.world = one.id; render(); } }, raw(one.name)))),
    tiles(sky('morning', '🌅', 'Morning', 'orange'), sky('noon', '☀️', 'Noon', 'orange'), sky('night', '🌙', 'Night', 'blue'),
      sky('clear', '🌤️', 'Clear', 'blue'), sky('rain', '🌧️', 'Rain', 'blue'), sky('thunder', '⛈️', 'Thunder', 'purple')),
    h('h2', 'Difficulty'),
    world ? level && difficulty(level.value, (event, one) => change(event, 'setInWorld', world.id, 'difficulty', one))
      : difficulty(settings.difficulty, (event, one) => change(event, 'saveSettings', { difficulty: one })),
    h('h2', 'Rules'),
    world ? tiles(world.rules.filter((rule) => rule.type === 'switch').map((rule) => switchTile(`rule-${rule.id}`, WORLD_ICONS[rule.id] || (rule.value === 'on' ? '✅' : '⬜'), rule.name, rule.value === 'on', 'setInWorld', world.id, rule.id)))
      : tiles(Object.entries(RULES).filter(([id]) => id in rules).map(([id, [icon, name]]) => switchTile(`rule-${id}`, icon, name, rules[id], 'setRule', id))),
    h('button.wide', { id: 'more-worlds', onclick: () => go('worlds') }, 'Everything about worlds'));
}

function peopleTab() {
  const { server, operators } = app.state;
  const operator = (name) => operators.some((one) => one.toLowerCase() === name.toLowerCase());
  return h('section', h('h1', 'Players'),
    !running() ? offHint() : !server.players.length ? h('p.hint', 'Nobody is on right now.')
      : h('div.stack', server.players.map(({ name, since }) => h('button.player', { id: `player-${name}`, onclick: () => playerSheet(name) },
        playerHead(name), h('span', h('strong', raw(name)), h('span.help.block', operator(name) ? 'operator' : duration(Date.now() - since))), h('span.help', '›')))),
    h('button.wide', { id: 'all-players', onclick: () => go('players') }, 'Who may join, operators, bans'));
}

const PRANKS = [['sound', '👻', 'Scary sound'], ['lag', '🐌', 'Fake lag'], ['boom', '💣', 'Fake explosion'], ['ban', '🚫', 'Fake ban'], ['spin', '🌀', 'Spin'], ['chickens', '🐔', 'Chicken rain'], ['vanish', '🎩', 'Things gone'], ['song', '🎵', 'Song'], ['stop', '✋', 'Stop']];

function playerSheet(name) {
  const others = app.state.server.players.map((one) => one.name).filter((one) => one !== name);
  const pranks = app.state.features?.find((module) => module.id === 'troll');
  const isOperator = app.state.operators.some((one) => one.toLowerCase() === name.toLowerCase());
  const small = (action, icon, text, colour) => tile({ id: `to-${action}`, icon, name: text, colour, onclick: (event) => press(event, 'toPlayer', action, name) });
  const list = async (action, question) => {
    $('dialog').close();
    if (question && !(await confirmFirst(question))) return;
    if (await act(null, () => call('player', action, name))) { buzz(20); notice('ok', 'Done.'); }
  };
  const to = (action, title) => sheet(title, h('div.stack', others.map((other) => h('button.player', { onclick: () => { $('dialog').close(); press(null, 'toPlayer', action, name, other); } }, playerHead(other), h('strong', raw(other))))));
  sheet(raw(name),
    tiles(
      others.length > 0 && [
        tile({ id: 'to-goto', icon: '🧭', name: 'Send to…', colour: 'blue', onclick: () => to('goto', 'Send to whom?') }),
        tile({ id: 'to-bring', icon: '🧲', name: 'Bring here…', colour: 'blue', onclick: () => to('bring', 'Bring whom?') })],
      small('heal', '❤️', 'Heal', 'red'), small('food', '🍖', 'Food', 'green'),
      small('survival', '⛏️', 'Survival', 'grey'), small('creative', '🧱', 'Creative', 'grey'), small('spectator', '👁️', 'Watching', 'grey')),
    h('h3', 'Pranks'),
    pranks && isOn(pranks) ? tiles(PRANKS.map(([id, icon, text]) => small(`troll-${id}`, icon, text, 'purple')))
      : pranks && h('button.wide', { id: 'pranks-on', onclick: async (event) => { if (!(await act(event, () => call('setFeature', 'troll.enabled', true)))) return;
        await lookAgain();
        playerSheet(name);
      } }, 'Switch pranks on'),
    h('h3', 'Rights'),
    h('div.row',
      h('button', { id: 'op', onclick: () => list(isOperator ? 'deop' : 'op', !isOperator && { title: `Make ${name} an operator?`, text: 'Operators can use every command, also those that stop the server.', yes: 'Make operator' }) }, isOperator ? 'Remove operator' : 'Make operator'),
      h('button', { id: 'kick', onclick: () => list('kick') }, 'Kick'),
      h('button.danger', { id: 'ban', onclick: () => list('ban', { title: `Ban ${name}?`, text: 'They can not join again until you unban them.', yes: 'Ban', danger: true }) }, 'Ban')));
}

const MORE = [
  ['settings', '🛠️', 'Server settings', 'Name, players, memory, passwords, updates'],
  ['features', '🧩', 'Features', 'Homes, kits, shops and all the rest'],
  ['worlds', '🗺️', 'Worlds', 'Add, start over, rules of each world'],
  ['kit', '🎁', 'Starter kit', 'What new players get'],
  ['discord', '🤖', 'Discord', 'Channels, roles, welcome, log'],
  ['plugins', '🔌', 'Plugins', 'Find, add, switch off'],
  ['backups', '💾', 'Backups', 'Make one, go back to one'],
  ['console', '⌨️', 'Console', 'What the server says, and commands'],
];

function moreTab() {
  const { version, computer, servers } = app.state;
  const open = (id) => {
    // The bot's settings are a part of the Features page.
    if (id === 'discord') app.values.category = 'your-discord';
    else if (id === 'features' && app.values.category === 'your-discord') app.values.category = undefined;
    go(id === 'discord' ? 'features' : id);
  };
  return h('section', h('h1', 'Settings'),
    h('div.stack', MORE.map(([id, icon, name, text]) => h('button.player', { id: `more-${id}`, onclick: () => open(id) }, h('span.icon', { 'aria-hidden': 'true' }, icon), h('span', h('strong', name), h('span.help.block', text)), h('span.help', '›')))),
    servers.length > 1 && h('button.wide', { id: 'more-servers', onclick: () => go('servers') }, 'Another server'),
    'vibrate' in navigator && h('label.panel.line', h('span', 'Vibrate', h('span.help.block', 'When you press a button, somebody joins, or the server goes on or off.')),
      toggle({ id: 'vibrate', checked: localStorage.getItem('quiet') !== 'yes', label: 'Vibrate', onchange: (e) => localStorage.setItem('quiet', e.target.checked ? 'no' : 'yes') })),
    h('p.small', 'To have this like an app, choose Add to Home Screen in the menu of your browser.'),
    h('p.small', raw(`Cubora ${version} · ${computer}`)),
    h('button.wide', { id: 'forget-phone', onclick: async () => {
      if (!(await confirmFirst({ title: 'Forget the launcher?', text: 'To use this phone again, scan a new code on the computer.', yes: 'Forget', danger: true }))) return;
      phoneLink.forget();
      app.trouble = 'gone';
      render(true);
    } }, 'Forget the launcher on this phone'));
}

function serversTab() {
  return h('section', h('h1', 'Which server?'),
    h('div.stack', app.state.servers.map((one) => h('button.player', { id: `server-${one.id}`, className: `player ${one.state}`, onclick: async () => {
      Object.assign(app, { server: one.id, tag: null, values: {}, heads: {}, lines: [], page: 'deck' });
      await lookAgain();
      render(true);
      readStats();
    } }, h('i.dot'), h('span', h('strong', raw(one.name)), h('span.help.block', raw(`Minecraft ${one.minecraft}`))), h('span.help', STATES[one.state])))),
    !app.state.servers.length && h('p.hint', 'There is no server yet. Set one up in the launcher on the computer.'));
}
