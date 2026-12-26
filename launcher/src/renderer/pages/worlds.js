'use strict';

/* Settings that belong to one world, and making more worlds. */

const readWorlds = () => app.state.server.state === 'running' && act(null, async () => { await call('readWorlds'); await call('readWorld'); });

function worldsPage() {
  const { worlds, server } = app.state;
  const all = worlds?.list.filter((one) => !one.removed) || [];
  const world = all.find((one) => one.id === app.values.world) || all[0];
  const adding = app.values.addWorld;
  const hasLobby = worlds?.lobby === 'ready' && server.state === 'running';
  const inLobby = hasLobby && app.values.world === 'lobby';
  return h('section', head('Worlds', !adding && h('button', { id: 'add-world', disabled: ['starting', 'stopping'].includes(server.state), onclick: () => { app.values.addWorld = {}; render(); } }, 'Add a world')),
    adding && addWorldPanel(adding),
    waitingWorldsPanel(),
    worlds && h('div.row.tabs', { role: 'tablist', 'aria-label': 'Worlds' }, all.map((one) => h('button', {
      id: `world-${one.id}`, role: 'tab', 'aria-selected': String(one === world && !inLobby), onclick: () => { app.values.world = one.id; render(); },
    }, one.name)), hasLobby && h('button', {
      id: 'world-lobby', role: 'tab', 'aria-selected': String(inLobby), onclick: () => { app.values.world = 'lobby'; render(); },
    }, 'Lobby')),
    worlds?.lobby === 'building' && h('p.hint', 'The lobby is still being built. This takes about a minute.'),
    !worlds && plainTypePanel(),
    server.state !== 'running'
      ? h('div.panel', h('p', server.state === 'stopped' ? 'Start the server to change its worlds.' : 'One moment…'), h('div.row', server.state === 'stopped' && powerButtons()), server.state === 'stopped' && !worlds && startOverRow())
      : inLobby ? lobbyPanel(worlds) : world ? worldPanels(world) : [plainWorldPanels(), !app.phone && h('div.panel', h('h2', 'Own sounds'), h('p.help', 'Be the pig: record the sounds of the game yourselves.'), soundsButton())],
    removedWorldsPanel());
}

const pressIn = (id) => (action, text) => h('button', { id: `do-${action}`, onclick: (event) => act(event, () => call('world', action, id)) }, text);

function skyPanel(id) {
  const press = pressIn(id);
  return h('div.columns',
    h('div.panel', h('h2', 'Time of day'), h('div.row', press('morning', 'Morning'), press('noon', 'Noon'), press('evening', 'Evening'), press('night', 'Night'))),
    h('div.panel', h('h2', 'Weather'), h('div.row', press('clear', 'Clear'), press('rain', 'Rain'), press('thunder', 'Thunder'))));
}

/** Normal, Lifesteal or Hardcore for a server with one world; also while it is off. */
function plainTypePanel() {
  const { features, waitingSettings } = app.state;
  const modules = ['hearts', 'hardcore'].map((id) => features?.find((one) => one.id === id));
  if (modules.some((one) => !one)) return null;
  const [hearts, hardcore] = modules.map(isOn);
  const waiting = Object.keys(waitingSettings).some((key) => key === 'hearts.enabled' || key === 'hardcore.enabled');
  return h('div.panel', survivalTypes('type', hearts ? 'lifesteal' : hardcore ? 'hardcore' : 'normal', (type) => act(null, () => call('setSurvivalType', type)).then(() => render())),
    waiting && h('p.help', 'It changes at the next start.'));
}

/** The same choice for one of several survival worlds. The other one goes off first: a world has one of the two. */
function worldType(world) {
  const [hearts, hardcore] = ['hearts', 'hardcore'].map((id) => world.features.find((one) => one.id === id));
  if (world.kind !== 'survival' || !hearts || !hardcore || hearts.locked || hardcore.locked) return null;
  return h('div.panel', survivalTypes('type', hearts.on ? 'lifesteal' : hardcore.on ? 'hardcore' : 'normal', async (type) => {
    await act(null, async () => {
      if (hearts.on) await call('setInWorld', world.id, 'hearts', false);
      if (hardcore.on) await call('setInWorld', world.id, 'hardcore', false);
      if (type !== 'normal') await call('setInWorld', world.id, type === 'lifesteal' ? 'hearts' : 'hardcore', true);
    });
    render();
  }));
}

/** The rules people look for first, above everything else. */
const mainRules = (...lines) => h('div.panel.lines', { id: 'main-rules' }, h('h2', 'Main rules'), lines);

/** The Nether and the End of a server with one world, which are settings of the whole server. */
function sideLines() {
  const module = app.state.features?.find((one) => one.id === 'mainrules');
  if (!module) return null;
  const waiting = app.state.waitingSettings;
  return [['nether', 'The Nether is open'], ['end', 'The End is open']].map(([id, title]) => {
    const setting = module.settings.find((one) => one.key === `mainrules.${id}`);
    if (!setting) return null;
    const open = !isOn(module) || (waiting[setting.key] ?? setting.value) === 'on';
    return h('div.line', h('div', h('strong', title), h('p.help', 'Off: nobody gets in, and who is inside is brought out. Nothing there is deleted.')),
      toggle({ id: `side-${id}`, checked: open, label: title, onchange: async (e) => {
        const on = e.target.checked;
        if (!isOn(module)) await act(null, () => call('setFeature', 'mainrules.enabled', true));
        changeFeature(setting.key, on);
      } }));
  });
}

/** A server with one plain world: the buttons and switches Minecraft has itself. */
function plainWorldPanels() {
  const { rules, settings } = app.state;
  const rule = (id, title, text) => h('div.line', h('div', h('strong', title), h('p.help', text)),
    toggle({ id: `rule-${id}`, checked: rules[id], disabled: !(id in rules), label: title, onchange: (event) => act(null, () => call('setRule', id, event.target.checked)) }));
  return [
    mainRules(rule('keepInventory', 'Keep inventory', 'Players keep their items and XP when they die.'), sideLines()),
    skyPanel(),
    h('div.panel.lines',
      rule('alwaysDay', 'Always day', 'The sun stays up.'),
      rule('sameWeather', 'Always clear weather', 'No rain or storms.'),
      rule('noGriefing', 'Mobs do not damage blocks', 'Creepers leave your house alone. Villagers then stop farming too.'),
      // Only newer Minecraft has this as a rule; older versions have it under Server settings.
      !('pvp' in settings) && rule('pvp', 'Players can hurt each other', 'Also called PvP.'),
      rule('mobSpawning', 'Animals and monsters appear', 'Off: no new ones appear by themselves.'),
      rule('fallDamage', 'Falling hurts', 'Off: no damage from heights.'),
      rule('healing', 'Health comes back by itself', 'When players have eaten enough.'),
      rule('quickRespawn', 'Respawn at once', 'No death screen.'),
      rule('phantoms', 'Phantoms', 'They attack players who do not sleep for days.'),
      rule('advancements', 'Tell everyone about advancements', 'The message in the chat.'),
      h('div.line', h('div', h('strong', 'Difficulty'), h('p.help', 'Peaceful removes the monsters.')),
        select({ id: 'world-difficulty', value: settings.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => act(null, () => call('saveSettings', { difficulty: e.target.value })) }))),
    h('p.small', 'To use more commands in the game, make yourself an operator on the Players page.')];
}

/** One of several worlds, as Cubora describes it. */
function worldPanels(world) {
  const set = async (key, value) => {
    const answer = await act(null, () => call('setInWorld', world.id, key, value));
    if (answer) notice('ok', answer);
    render(); // also puts a switch back that was refused
  };
  const control = (rule) => (rule.id === 'twist' ? null : rule.type === 'choice'
    ? select({ id: `rule-${rule.id}`, value: rule.value, options: rule.labels ? rule.options.map((one) => [one, rule.labels[one] || one]) : rule.options, onchange: (e) => set(rule.id, e.target.value) })
    : toggle({ id: `rule-${rule.id}`, checked: rule.value === 'on', label: rule.name, onchange: (e) => set(rule.id, e.target.checked) }));
  const search = (app.values.worldSearch || '').toLowerCase();
  const features = world.features.map((one) => ({ ...one, ...describe(one.id, { name: one.name, text: one.about }) }))
    .filter((one) => !search || `${one.id} ${one.name} ${one.text}`.toLowerCase().includes(search))
    .sort((a, b) => b.on - a.on);
  const othersOpen = app.state.worlds.list.some((one) => !one.removed && one.id !== world.id);
  const twist = world.rules.some((one) => one.id === 'twist');
  const first = ['keep-inventory', 'nether', 'end'].map((id) => world.rules.find((one) => one.id === id)).filter(Boolean);
  const ruleLine = (rule) => h('div.line', h('div', h('strong', rule.name), h('p.help', rule.about)), control(rule));
  const parts = [['features', 'Features'], ['rules', 'Rules'], ...(twist ? [['twists', 'Funny twists']] : []), ['sky', 'Time and weather'], ['map', 'Map and name']];
  const part = parts.some(([id]) => id === app.values.worldPart) ? app.values.worldPart : 'features';
  const content = {
    features: () => [worldType(world), h('div.panel.lines', h('h2', `Features in ${world.name}`),
      h('p.help', 'These switches only change this world. How a feature works is set for the whole server on the Features page.'),
      h('input', { id: 'world-search', type: 'search', placeholder: 'Search features', value: app.values.worldSearch || '', oninput: (e) => { app.values.worldSearch = e.target.value; render(); } }),
      features.map((one) => h('div.line', h('div', h('strong', one.name), h('p.help', one.locked ? 'Does not fit this kind of world.' : one.text)),
        toggle({ id: `in-world-${one.id}`, checked: one.on, disabled: one.locked, label: `${one.name} in ${world.name}`, onchange: (e) => set(one.id, e.target.checked) }))))],
    rules: () => h('div.panel.lines', h('h2', `Rules in ${world.name}`), world.rules.filter((rule) => rule.id !== 'twist' && !first.includes(rule)).map(ruleLine)),
    twists: () => twistPanel(world, set),
    sky: () => skyPanel(world.id),
    map: () => [
      h('div.panel', h('h2', 'Start over or bring a spawn'),
        h('div.row',
          world.renew && h('button', { id: 'new-map', onclick: (event) => renewWorld(event, world, false) }, world.kind === 'skyblock' ? 'New islands for everyone' : 'New map'),
          world.renew && world.kind !== 'skyblock' && h('button', { id: 'same-map', onclick: (event) => renewWorld(event, world, true) }, 'Same map from the start'),
          world.build && !app.phone && h('button', { id: 'build-spawn', onclick: (event) => bringBuild(event, world.id, `Build it at the spawn of ${world.name}?`, 'Everything that stands in its place at the spawn is replaced. Make a backup on the Backups page first if you are not sure.') }, 'Upload a spawn'),
          world.plain && h('button', { id: 'plain-world', onclick: (event) => plainWorld(event, world) }, 'Make it plain Minecraft')),
        !app.phone && h('p.help', 'A spawn is a .schem file (from WorldEdit or a website with buildings) or a .nbt file from a structure block.')),
      (!world.main || othersOpen) && h('div.panel', h('h2', 'This world'), h('div.row',
        !world.main && h('input', { id: 'world-name', maxLength: 32, value: app.values.worldName ?? world.name, 'aria-label': 'Name of the world', oninput: (e) => { app.values.worldName = e.target.value; } }),
        !world.main && h('button', { id: 'rename-world', onclick: (event) => worldTask(event, 'rename', world.id, $('world-name').value) }, 'Rename'),
        othersOpen && h('button', {
          id: 'remove-world',
          onclick: async (event) => {
            const button = { currentTarget: event.currentTarget };
            if (await confirmFirst({ title: `Close ${world.name}?`, text: 'Everyone in it is taken out, and nobody can go there until you open it again. Its files stay.', yes: 'Close it', danger: true })) worldTask(button, 'remove', world.id);
          },
        }, 'Close this world'))),
    ],
  };
  return [
    first.length > 0 && mainRules(first.map(ruleLine)),
    h('div.row.tabs.parts', { role: 'tablist', 'aria-label': `Settings of ${world.name}` }, parts.map(([id, name]) => h('button', {
      id: `part-${id}`, role: 'tab', 'aria-selected': String(id === part), onclick: () => { app.values.worldPart = id; render(); },
    }, name, id === 'features' && h('span.count', `${features.filter((one) => one.on).length} on`)))),
    content[part](),
  ];
}

async function afterWorld(event, ...request) {
  const answer = await act(event, () => call(...request));
  if (!answer) return;
  notice('ok', answer);
  render();
}

async function renewWorld({ currentTarget }, world, same) {
  const text = `${world.kind === 'skyblock' ? 'Every island is given up' : same ? 'The map is made again as it was on the first day' : 'A new map is made'}, and everyone starts there without items. ${world.kind === 'skyblock' ? '' : 'The old map stays on your disk. '}The server pauses for a moment.`;
  if (await confirmFirst({ title: `Start over in ${world.name}?`, text, yes: 'Start over', danger: true })) afterWorld({ currentTarget }, 'renewWorld', world.id, same);
}

async function plainWorld({ currentTarget }, world) {
  if (await confirmFirst({ title: `Plain Minecraft in ${world.name}?`, text: 'Everything Cubora adds to the game is switched off in this world. You can switch single features on again below.', yes: 'Switch off' })) afterWorld({ currentTarget }, 'plainWorld', world.id);
}

async function bringBuild({ currentTarget }, id, title, text) {
  const file = await act({ currentTarget }, () => call('chooseBuild'));
  if (file && await confirmFirst({ title, text, yes: 'Build it' })) afterWorld({ currentTarget }, 'placeBuild', id, file);
}

function lobbyPanel(worlds) {
  if (app.phone) return h('div.panel', h('h2', 'Lobby'), h('p.help', 'You can bring a lobby of your own on the computer.'), worlds.ownLobby && h('div.row', h('button', { id: 'village-lobby', onclick: (event) => afterWorld(event, 'villageLobby') }, 'Back to the village')));
  return h('div.panel', h('h2', 'Lobby'),
    h('p.help', worlds.ownLobby ? 'Players arrive in the lobby you uploaded.' : 'Players arrive in the village. You can also use a lobby of your own, from a .schem or .nbt file.'),
    h('div.row', h('button', { id: 'build-lobby', onclick: (event) => bringBuild(event, 'lobby', 'Use this as the lobby?', 'Players arrive in it from now on, with the figures in front of them. The village stays, and you can go back to it here.') }, 'Upload a lobby'),
      worlds.ownLobby && h('button', { id: 'village-lobby', onclick: (event) => afterWorld(event, 'villageLobby') }, 'Back to the village')));
}

/** For a server with one plain world, while it is off. */
function startOverRow() {
  return h('div.row', h('button', {
    id: 'start-over',
    onclick: async ({ currentTarget }) => {
      if (await confirmFirst({ title: 'Start over with a new world?', text: 'A new map is made at the next start, and everyone begins without items. The old world stays on your disk, in the folder old-worlds.', yes: 'Start over', danger: true })) afterWorld({ currentTarget }, 'startOver');
    },
  }, 'Start over with a new world'));
}

/** One line with a box to tick. */
const tickLine = (id, title, text, checked, onchange) => h('div.line', h('div', h('strong', title), h('p.help', text)),
  h('input', { id, type: 'checkbox', checked, 'aria-label': title, onchange }));

/** The funny twists of one world: tick as many as you like. */
function twistPanel(world, set) {
  const rule = world.rules.find((one) => one.id === 'twist');
  if (!rule) return null;
  const picked = ['off', 'random'].includes(rule.value) ? [] : rule.value.split(',');
  const offered = app.state.twists.filter((one) => rule.options.includes(one.id));
  // The one just ticked goes last, so that it replaces what does not go with it, such as giant and tiny.
  const tick = (id, on) => {
    const list = picked.filter((one) => one !== id);
    if (on) list.push(id);
    set('twist', list.join(',') || 'off');
  };
  const line = (one) => tickLine(`twist-${one.id}`, one.name, one.text, picked.includes(one.id), (e) => tick(one.id, e.target.checked));
  // A variant, such as tiny legs, is one tick under its mode and changes it.
  const mode = (one) => {
    const variant = offered.find((other) => other.of === one.id);
    if (!variant) return line(one);
    const legs = picked.includes(variant.id);
    return [
      tickLine(`twist-${one.id}`, one.name, one.text, legs || picked.includes(one.id), (e) => tick(legs ? variant.id : one.id, e.target.checked)),
      (legs || picked.includes(one.id)) && h('div.variant', tickLine(`twist-${variant.id}`, variant.name, variant.text, legs, (e) => tick(e.target.checked ? variant.id : one.id, true))),
    ];
  };
  return h('div.panel.lines', h('h2', `Challenges in ${world.name}`),
    h('p.help', 'Something is different in this world. Tick as many as you like.'),
    tickLine('twist-random', 'Surprise us', 'A new mode by chance every 20 minutes.', rule.value === 'random', (e) => set('twist', e.target.checked ? 'random' : 'off')),
    offered.filter((one) => !one.of && !one.apart).map(mode),
    h('h3', 'Sounds'),
    offered.filter((one) => one.apart).map(line),
    soundsButton());
}

const soundsButton = () => !app.phone && h('div.row', h('button', { id: 'open-sounds', onclick: () => go('sounds') }, 'Record our own sounds'));

async function worldTask(event, task, id, name) {
  const answer = await act(event, () => call('worldTask', task, id, name));
  if (!answer) return;
  app.values.worldName = undefined;
  notice('ok', answer);
  render();
}

function addWorldPanel(adding) {
  const { worldKinds, worlds, waitingWorlds, server, busy } = app.state;
  // A running Cubora says itself what it can make; plain words for it come from the launcher.
  const kinds = (worlds ? worlds.kinds.map((kind) => ({ id: kind.id, name: kind.name, text: kind.about, ...worldKinds.find((one) => one.id === kind.id), exists: kind.exists })) : worldKinds)
    .filter((kind) => kind.many || (!kind.exists && !waitingWorlds.some((one) => one.kind === kind.id)));
  // A world of one's own becomes a survival world with the user's map in it.
  const own = !app.phone && adding.kind === 'own';
  const kind = own ? { id: 'survival', name: adding.world?.name || 'My world', text: 'A world you already have, as a folder or a zip. The original is not touched.' }
    : kinds.find((one) => one.id === adding.kind) || kinds[0];
  const extras = app.state.worldExtras.filter((one) => !one.not.includes(kind.id));
  return h('form.panel.form', {
    onsubmit: async (event) => {
      event.preventDefault();
      const name = $('new-world-name').value;
      if (own && !adding.world) return notice('warn', 'Choose your world first.');
      if (own && server.state === 'running' && !(await confirmFirst({ title: 'Add your world now?', text: 'The server starts again to load it. Everyone who is on is disconnected for a moment.', yes: 'Add it' }))) return;
      const answer = await act({ currentTarget: $('make-world') }, () => call('createWorld', kind.id, name,
        kind.id === 'fun' ? adding.twists || [] : [], (adding.features || []).filter((id) => extras.some((one) => one.id === id)), own ? adding.world.folder : null));
      if (!answer) return;
      app.values.addWorld = null;
      notice('ok', answer);
      render();
    },
  }, h('h2', 'Add a world'),
  !worlds && !waitingWorlds.length && h('p', 'With a second world your server also gets a lobby: a village where players arrive and choose where to go.'),
  field('Kind', select({ id: 'new-world-kind', value: own ? 'own' : kind.id, options: [...kinds.map((one) => [one.id, one.name]), ...(app.phone ? [] : [['own', 'My own world (folder or zip)']])],
    onchange: (e) => { app.values.addWorld = { kind: e.target.value }; render(); } }), kind.text),
  own && h('div.field', h('span.label', 'Your world'), worldPicker(adding.world, (world) => { adding.world = world; render(); })),
  field('Name', h('input', { id: 'new-world-name', maxLength: 32, value: adding.name ?? kind.name, oninput: (e) => { adding.name = e.target.value; } })),
  kind.id === 'fun' && h('div.lines', h('h3', 'What is different there?'), h('p.help', 'Tick what you like. With nothing ticked, a new one is drawn by chance from time to time.'),
    app.state.twists.map((one) => tickLine(`new-twist-${one.id}`, one.name, one.text, Boolean(adding.twists?.includes(one.id)), (e) => {
      adding.twists = (adding.twists || []).filter((id) => id !== one.id);
      if (e.target.checked) adding.twists.push(one.id);
    }))),
  h('div.lines', h('h3', 'What else should be in it?'), h('p.help', 'For example survival with Lifesteal hearts. What is on for the whole server is there anyway, and you can change every switch later.'),
    h('div.extras', extras.map((one) => {
      const { name, text } = describe(one.id, { name: one.id, text: '' });
      return h('label.extra', { title: text }, h('input', { id: `new-extra-${one.id}`, type: 'checkbox', checked: Boolean(adding.features?.includes(one.id)), onchange: (e) => {
        // Hearts and hardcore lives both count deaths, so a world has one of the two.
        const rival = { hearts: 'hardcore', hardcore: 'hearts' }[one.id];
        adding.features = (adding.features || []).filter((id) => id !== one.id && !(e.target.checked && id === rival));
        if (e.target.checked) adding.features.push(one.id);
        render();
      } }), h('span', name));
    }))),
  h('div.row', h('button.primary', { id: 'make-world', disabled: Boolean(busy) }, server.state === 'stopped' ? 'Make it at the next start' : 'Make the world'),
    h('button', { type: 'button', onclick: () => { app.values.addWorld = null; render(); } }, 'Cancel')));
}

function waitingWorldsPanel() {
  const { waitingWorlds, server } = app.state;
  if (!waitingWorlds.length) return null;
  return h('div.panel.lines', h('h2', server.state === 'stopped' ? 'Made at the next start' : 'Being made'),
    waitingWorlds.map((one) => h('div.line', h('span', one.name),
      server.state === 'stopped' && h('button.small', { onclick: (event) => act(event, () => call('dropWaitingWorld', one.id)) }, 'Leave out'))));
}

function removedWorldsPanel() {
  const { worlds, server } = app.state;
  const removed = worlds?.list.filter((one) => one.removed) || [];
  if (!removed.length || server.state !== 'running') return null;
  return h('div.panel.lines', h('h2', 'Closed worlds'),
    removed.map((one) => h('div.line', h('span', one.name), h('button.small', { onclick: (event) => worldTask(event, 'restore', one.id) }, 'Open again'))));
}
