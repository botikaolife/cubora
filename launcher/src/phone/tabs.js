'use strict';

/* The other tabs: the world, the players, and the way to everything else. */

const RULES = {
  alwaysDay: 'Always day', sameWeather: 'Always clear weather', keepInventory: 'Keep items on death', pvp: 'Players can hurt each other',
  noGriefing: 'Mobs do not damage blocks', mobSpawning: 'Animals and monsters appear', fallDamage: 'Falling hurts', healing: 'Health comes back by itself',
  quickRespawn: 'Respawn at once', phantoms: 'Phantoms', advancements: 'Tell everyone about advancements',
};

const offHint = () => h('p.hint', app.state.server.state === 'stopped' ? 'Start the server to change this.' : 'One moment…');

/** A row that leads somewhere. */
function row({ id, picture, name, note, className = '', onclick }) {
  return h('button.entry', { id, className: `entry ${className}`, onclick }, picture, h('span', h('strong', name), note && h('span.help.block', note)), icon('chevron-right'));
}

function worldTab() {
  const { worlds, rules, settings } = app.state;
  if (!running()) return h('section', h('h1', 'World'), offHint());
  const all = worlds?.list.filter((one) => !one.removed) || [];
  const world = all.find((one) => one.id === app.values.world) || all[0];
  const change = async (event, ...request) => {
    const done = await act(event, async () => { await call(...request); return true; });
    if (done) buzz(20);
    else render(); // a switch goes back to what is so
  };
  const sky = (...list) => h('div.sky', list.map(([action, picture, name]) => h('button', { id: `sky-${action}`, onclick: (event) => change(event, 'world', action, world?.id) }, icon(picture), h('span', name))));
  const rule = (id, name, on, ...request) => h('label.line', h('span', name), toggle({ id, checked: on, label: name, onchange: () => change(null, ...request, !on) }));
  const difficulty = (value, set) => h('div.levels', { role: 'group', 'aria-label': 'Difficulty' }, ['peaceful', 'easy', 'normal', 'hard'].map((one) => h('button', {
    id: `difficulty-${one}`, 'aria-pressed': String(one === value), onclick: (event) => set(event, one),
  }, one[0].toUpperCase() + one.slice(1))));
  const level = world?.rules.find((one) => one.id === 'difficulty');
  return h('section',
    h('h1', 'World'),
    all.length > 1 && h('div.chips', all.map((one) => h('button', { id: `world-${one.id}`, 'aria-pressed': String(one === world), onclick: () => { app.values.world = one.id; render(); } }, raw(one.name)))),
    h('h2', 'Time'), sky(['morning', 'sunrise', 'Morning'], ['noon', 'sun', 'Noon'], ['evening', 'sunset', 'Evening'], ['night', 'moon', 'Night']),
    h('h2', 'Weather'), sky(['clear', 'cloud-sun', 'Clear'], ['rain', 'cloud-rain', 'Rain'], ['thunder', 'cloud-lightning', 'Thunder']),
    (!world || level) && [h('h2', 'Difficulty'),
      world ? difficulty(level.value, (event, one) => change(event, 'setInWorld', world.id, 'difficulty', one))
        : difficulty(settings.difficulty, (event, one) => change(event, 'setDifficulty', one))],
    h('h2', 'Rules'),
    h('div.panel.rules', world ? world.rules.filter((one) => one.type === 'switch').map((one) => rule(`rule-${one.id}`, one.name, one.value === 'on', 'setInWorld', world.id, one.id))
      : Object.entries(RULES).filter(([id]) => id in rules).map(([id, name]) => rule(`rule-${id}`, name, rules[id], 'setRule', id))),
    !helper() && row({ id: 'more-worlds', picture: icon('map'), name: 'All worlds', note: 'Add one, start one over, more rules', onclick: () => go('worlds') }));
}

function peopleTab() {
  const { server, operators = [] } = app.state;
  const operator = (name) => operators.some((one) => one.toLowerCase() === name.toLowerCase());
  return h('section', h('h1', 'Players'),
    !running() ? offHint() : !server.players.length ? h('p.hint', 'Nobody is on right now.')
      : h('div.group', server.players.map(({ name, since }) => row({ id: `player-${name}`, picture: playerHead(name), name: raw(name), note: `${operator(name) ? 'Operator · ' : ''}${duration(Date.now() - since)}`, onclick: () => playerSheet(name) }))),
    !helper() && row({ id: 'all-players', picture: icon('shield'), name: 'Who may join', note: 'Whitelist, operators, bans', onclick: () => go('players') }));
}

const PRANKS = [['sound', 'Scary sound'], ['lag', 'Fake lag'], ['boom', 'Fake explosion'], ['ban', 'Fake ban'], ['spin', 'Spin'], ['chickens', 'Chicken rain'], ['vanish', 'Things gone'], ['song', 'Song'], ['stop', 'Stop']];

function playerSheet(name) {
  const others = app.state.server.players.map((one) => one.name).filter((one) => one !== name);
  const pranks = app.state.features?.find((module) => module.id === 'troll');
  const isOperator = (app.state.operators || []).some((one) => one.toLowerCase() === name.toLowerCase());
  const small = (action, picture, text) => h('button', { id: `to-${action}`, onclick: (event) => press(event, 'toPlayer', action, name) }, picture && icon(picture), h('span', text));
  const list = async (action, question) => {
    $('dialog').close();
    if (question && !(await confirmFirst(question))) return;
    if (await act(null, async () => { await call('player', action, name); return true; })) { buzz(20); notice('ok', 'Done.'); }
  };
  const to = (action, title) => sheet(title, h('div.group', others.map((other) => row({ picture: playerHead(other), name: raw(other), onclick: () => { $('dialog').close(); press(null, 'toPlayer', action, name, other); } }))));
  sheet(raw(name),
    h('div.grid',
      others.length > 0 && [
        h('button', { id: 'to-goto', onclick: () => to('goto', 'Send to whom?') }, icon('compass'), h('span', 'Send to…')),
        h('button', { id: 'to-bring', onclick: () => to('bring', 'Bring whom?') }, icon('magnet'), h('span', 'Bring here…'))],
      small('heal', 'heart-pulse', 'Heal'), small('food', 'utensils', 'Give food')),
    h('h3', 'Game mode'),
    h('div.grid', small('survival', 'pickaxe', 'Survival'), small('creative', 'box', 'Creative'), small('adventure', 'map', 'Adventure'), small('spectator', 'eye', 'Spectator')),
    pranks && isOn(pranks) && [h('h3', 'Pranks'), h('div.grid.three', PRANKS.map(([id, text]) => small(`troll-${id}`, null, text)))],
    h('h3', 'Rights'),
    h('div.grid.three',
      !helper() && h('button', { id: 'op', onclick: () => list(isOperator ? 'deop' : 'op', !isOperator && { title: `Make ${name} an operator?`, text: 'Operators can use every command, also those that stop the server.', yes: 'Make operator' }) }, isOperator ? 'Remove operator' : 'Make operator'),
      h('button', { id: 'kick', onclick: () => list('kick') }, 'Kick'),
      !helper() && h('button.danger', { id: 'ban', onclick: () => list('ban', { title: `Ban ${name}?`, text: 'They can not join again until you unban them.', yes: 'Ban', danger: true }) }, 'Ban')));
}

const MORE = [
  ['settings', 'settings', 'Server settings', 'Name, players, memory, passwords, updates'],
  ['features', 'puzzle', 'Features', 'Homes, kits, shops and all the rest'],
  ['worlds', 'map', 'Worlds', 'Add, start over, rules of each world'],
  ['kit', 'backpack', 'Starter kit', 'What new players get'],
  ['discord', 'bot', 'Discord', 'Channels, roles, welcome, log'],
  ['plugins', 'plug', 'Plugins', 'Find, add, switch off'],
  ['backups', 'archive', 'Backups', 'Make one, go back to one'],
  ['console', 'terminal', 'Console', 'What the server says, and commands'],
];

function moreTab() {
  const { version, computer, servers } = app.state;
  const open = (id) => {
    // The bot's settings are a part of the Features page.
    if (id === 'discord') app.values.category = 'your-discord';
    else if (id === 'features' && app.values.category === 'your-discord') app.values.category = undefined;
    go(id === 'discord' ? 'features' : id);
  };
  return h('section', h('h1', 'More'),
    helper() ? h('p.hint', `You help with this server. Whoever runs it on ${computer} can give you more rights.`)
      : h('div.group', MORE.map(([id, picture, name, note]) => row({ id: `more-${id}`, picture: icon(picture), name, note, onclick: () => open(id) }))),
    h('div.group',
      servers.length > 1 && row({ id: 'more-servers', picture: icon('server'), name: 'Another server', onclick: () => go('servers') }),
      phoneLink.leave && row({ id: 'leave', picture: icon('laptop'), name: 'My computers', note: 'Other launchers you can control', onclick: () => phoneLink.leave() }),
      row({ id: 'forget-phone', picture: icon('log-out'), name: 'Forget this launcher', note: 'This phone can not control it any more', onclick: async () => {
        if (!(await confirmFirst({ title: 'Forget the launcher?', text: 'To use this phone again, scan a new code on the computer.', yes: 'Forget', danger: true }))) return;
        phoneLink.forget();
        app.trouble = 'gone';
        render(true);
      } })),
    'vibrate' in navigator && h('label.panel.line', h('span', 'Vibrate', h('span.help.block', 'When you press a button, somebody joins, or the server goes on or off.')),
      toggle({ id: 'vibrate', checked: !phoneLink.quiet(), label: 'Vibrate', onchange: (e) => phoneLink.quiet(!e.target.checked) })),
    !phoneLink.far && h('p.small', 'To have this like an app, choose Add to Home Screen in the menu of your browser.'),
    h('p.small', raw(`Cubora ${version} · ${computer}`)));
}

function serversTab() {
  return h('section', h('h1', 'Which server?'),
    h('div.group', app.state.servers.map((one) => row({ id: `server-${one.id}`, className: one.state, picture: h('i.dot'), name: raw(one.name), note: h('span', STATES[one.state], raw(` · Minecraft ${one.minecraft}`)), onclick: async () => {
      Object.assign(app, { server: one.id, tag: null, values: {}, heads: {}, lines: [], page: 'deck' });
      await lookAgain();
      render(true);
      readStats();
    } }))),
    phoneLink.leave && row({ id: 'leave', picture: icon('laptop'), name: 'My computers', onclick: () => phoneLink.leave() }),
    !app.state.servers.length && h('p.hint', 'There is no server yet. Set one up in the launcher on the computer.'));
}
