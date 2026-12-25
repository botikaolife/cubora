'use strict';

/* Setting up a server on this computer: a new one, a copy of one the user already has, or something from a friend. */

const newDraft = () => ({
  step: 0, survivalType: 'normal', world: null, onlineMode: true, passwords: true, bedrock: false, java: null, javaFor: null, found: null, setup: null, shared: null, me: '', name: 'My server', several: null, survival: true, kinds: {}, games: false, moderation: null, tour: true, features: new Set(), openCategory: null, root: null, rootFor: null, version: null,
  maxPlayers: 10, difficulty: 'normal', whitelist: true, owner: '', memoryMb: null, token: '', bot: null, eula: false, versions: null, versionsError: null,
});
let draft = newDraft();

// Longer names are cut off in Minecraft's server list.
const NAME_MAX = 32;

const STEPS = {
  shape: { title: 'One world, or a lobby with games?', body: shapeStep, ready: () => draft.several !== null && Boolean(draft.name.trim()) },
  found: { title: 'This is what we found', body: foundStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  received: { title: 'This is what you get', body: receivedStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  turns: { title: 'Run this server in turns', body: turnsStep, ready: () => Boolean(draft.me.trim()) },
  worlds: { title: 'Which game modes?', body: worldsStep, ready: () => draft.survival || pickedKinds().length > 0 },
  features: { title: 'Add what you like', body: featuresStep, next: () => (draft.features.size ? 'Next' : 'Keep it plain') },
  players: { title: 'Server basics', body: playersStep, ready: () => !nameIsBad(draft.owner) && !playersIsBad(draft.maxPlayers) && (Boolean(draft.setup) || draft.moderation !== null) },
  bot: { title: 'Do you want a Discord bot?', body: botStep, next: () => (draft.bot ? 'Next' : draft.token ? 'Check the token' : 'Skip for now') },
  finish: { title: 'Ready to install', body: finishStep, ready: () => draft.eula && Boolean(draft.version), next: () => 'Install' },
};

const steps = () => (draft.found ? ['found', 'bot', 'finish'] : draft.shared ? ['turns', 'finish'] : draft.setup ? ['received', 'players', 'bot', 'finish'] : ['shape', draft.several && 'worlds', 'features', 'players', 'bot', 'finish'].filter(Boolean));

function startSetup(found = null) {
  draft = newDraft();
  draft.owner = app.state.lastOwner || '';
  if (found) Object.assign(draft, { found, name: found.motd.replace(/§./g, '').trim().slice(0, NAME_MAX).trim() || 'My old server' });
  act(null, () => call('dropSetupBot'));
  loadVersions();
  go('setup');
}

/** Newer versions that Paper has not finished: shown crossed out, so nobody wonders where they are. */
function unfinishedVersions() {
  const possible = possibleVersions();
  return (draft.versions?.early || []).filter((one) => !possible.includes(one));
}

const crossedOut = (text) => [...text].map((letter) => `${letter}\u0336`).join('');

/** With the setup of a friend, as the main process read it. */
function startFromSetup(setup) {
  startSetup();
  Object.assign(draft, { setup, name: setup.name.slice(0, NAME_MAX), maxPlayers: Number(setup.server['max-players']) || 10, difficulty: setup.server.difficulty || 'normal' });
  render(true);
}

/** With a server that friends run in turns. */
function startJoining(shared) {
  startSetup();
  Object.assign(draft, { shared, name: shared.name, version: shared.minecraft, me: app.state.google.name || '' });
  render(true);
}

/**
 * Only versions that work: those Paper has finished, and for a server that is brought in or set up like a friend's,
 * the one it already had. A brought-in server can not go back to an older one.
 */
function possibleVersions() {
  const { versions, found, setup } = draft;
  if (!versions) return [];
  const had = found?.version || setup?.minecraft;
  // A world can not go back to an older Minecraft than it was played with.
  const atLeast = draft.world?.version;
  const usable = versions.versions.filter((one) => (!versions.early.includes(one) || one === had) && !(atLeast && atLeast.localeCompare(one, 'en', { numeric: true }) > 0));
  if (!found?.version) return usable;
  const at = versions.versions.indexOf(found.version);
  const newer = (a, b) => a.localeCompare(b, 'en', { numeric: true }) > 0;
  return usable.filter((one) => (at >= 0 ? versions.versions.indexOf(one) <= at : newer(one, found.version)));
}

function loadVersions() {
  const mine = draft;
  mine.versionsError = null;
  call('versions').then((all) => {
    mine.versions = all;
    const possible = possibleVersions();
    // An old server stays on the version it had, so nobody has to change theirs.
    const before = mine.found?.version || mine.setup?.minecraft;
    mine.version ||= possible.includes(before) ? before : possible.includes(all.recommended) ? all.recommended : possible[0] || null;
  }).catch((error) => { mine.versionsError = error.message; }).finally(() => app.page === 'setup' && render());
}

function setupPage() {
  if (app.state.installing) return installingPage();
  const all = steps();
  const step = STEPS[all[draft.step]];
  queueMicrotask(refreshNext); // once the page is in place
  return h('section.setup',
    h('p.small', `Step ${draft.step + 1} of ${all.length}`),
    h('h1', step.title),
    step.body(),
    h('div.row.end.actions',
      h('button', { id: 'back', onclick: () => { if (draft.step) { draft.step--; clearProblems(); render(true); } else go('add'); } }, 'Back'),
      h('button.primary', { id: 'next', onclick: next })));
}

/** The state of the Next button follows what is typed, without drawing the page again. */
function refreshNext() {
  const step = STEPS[steps()[draft.step]];
  const button = $('next');
  if (!button) return;
  button.disabled = step.ready ? !step.ready() : false;
  button.textContent = t(step.next?.() || 'Next');
}

const change = (values) => { Object.assign(draft, values); refreshNext(); };

function nameField(help) {
  return field('Name of the server', h('input', { id: 'name', value: draft.name, maxLength: NAME_MAX, oninput: (e) => change({ name: e.target.value }) }), help);
}

function versionField(help) {
  const { versions, versionsError } = draft;
  const possible = possibleVersions();
  return field('Minecraft version',
    versions && possible.length
      ? select({ id: 'version', value: draft.version, onchange: (e) => change({ version: e.target.value }),
        options: [
          ...unfinishedVersions().map((v) => [v, `${crossedOut(v)}  (Paper does not support it yet)`, true]),
          ...possible.map((v) => [v, v === draft.found?.version ? `${v} (as before)` : v === versions.recommended ? `${v} (recommended)` : versions.early.includes(v) ? `${v} (Paper still unfinished)` : v]),
        ] })
      : versions ? h('span.problem', `Paper has no version yet that can open worlds from Minecraft ${draft.found.version}.`)
        : versionsError ? h('span', `${versionsError} `, h('button.link', { type: 'button', onclick: () => { loadVersions(); render(); } }, 'Try again'))
          : h('span', 'Looking up versions…'),
    help);
}

function shapeStep() {
  const choice = (several, title, text) => h('button.choice', {
    id: several ? 'several' : 'one', role: 'radio', 'aria-checked': String(draft.several === several), onclick: () => { draft.several = several; render(); },
  }, h('strong', title), h('span', text));
  return h('div.form',
    h('div.choices', { role: 'radiogroup', 'aria-label': 'One world or a lobby with game modes' },
      choice(false, 'One survival world', 'Everyone joins straight into normal Minecraft, like a world you play with friends. Pick this if you are not sure.'),
      choice(true, 'Game modes', 'Survival, Skyblock, Lifesteal and more, one of them or several with a lobby to choose from. You pick next.')),
    draft.several === false && survivalTypes('setup-type', draft.survivalType, (type) => { draft.survivalType = type; render(); }),
    nameField(`What your friends see in their server list. Up to ${NAME_MAX} letters.`),
    versionField('Everyone who joins needs the same version in their Minecraft launcher.'),
    h('div.field', h('span.label', 'Your own world (optional)'),
      worldPicker(draft.world, (world) => {
        draft.world = world;
        if (world) draft.survival = true;
        if (!possibleVersions().includes(draft.version)) draft.version = possibleVersions()[0] || null;
        render();
      }),
      h('span.help', draft.world ? (draft.several ? 'It becomes the Survival world. The original is not touched.' : 'Your server starts in this world. The original is not touched.')
        : 'A world you already have, as a folder or a zip. Leave it empty for a new one.')),
    h('p.small', 'Not final: you can add game modes and worlds later too.'));
}

function foundStep() {
  const { found } = draft;
  const list = (title, names) => h('div.found', h('strong', title), h('span', names.length ? names.join(', ') : 'none'));
  return h('div.form',
    h('div.panel', list('Worlds', found.worlds), list('Plugins', found.plugins),
      h('div.found', h('strong', 'Minecraft'), h('span', found.version || 'not known')),
      h('div.found', h('strong', 'Size'), h('span', size(found.size))),
      h('p.help', found.file || found.folder)),
    found.mods > 0 && h('p.hint.warn', `This server also has ${found.mods} mods. Mods do not run on Paper, so blocks and items from them would be lost in the copy. The old server is not touched.`),
    h('p', 'Turn the old server off before you go on. You get a copy: worlds, plugins, players and settings. ',
      found.hasCubora ? 'Your Cubora settings stay.' : 'Cubora is added to it with every extra switched off, so it plays as before.'),
    nameField('Only for the list in this launcher.'),
    versionField(found.version ? 'A newer version is possible, but its worlds can not go back.' : 'Choose the version the server had, or a newer one. Worlds can not go back to an older one.'));
}

function receivedStep() {
  const { setup } = draft;
  const names = new Map(app.state.categories.flatMap((category) => category.features).map((feature) => [feature.id, feature.name]));
  const line = (title, list) => h('div.found', h('strong', title), h('span', list.length ? list.join(', ') : 'none'));
  const changed = Object.keys(setup.settings).length;
  return h('div.form',
    h('div.panel',
      line('Worlds', ['Survival', ...setup.worlds.map((one) => one.name), setup.games && 'Minigames'].filter(Boolean)),
      line('Extras', setup.features.map((id) => names.get(id) || id)),
      line('Settings', [changed && `${changed} changed by your friend`, 'the rules of each world'].filter(Boolean))),
    setup.plugins.length > 0 && h('p.hint.warn', `Your friend also uses these plugins, which are not included: ${setup.plugins.join(', ')}. You can add them on the Plugins page.`),
    h('p', 'The worlds are new and empty. What your friend built is not in a setup.'),
    nameField(`What your friends see in their server list. Up to ${NAME_MAX} letters.`),
    versionField(`Your friend uses ${setup.minecraft}.`));
}

function turnsStep() {
  const { shared } = draft;
  return h('div.form',
    h('div.panel',
      h('div.found', h('strong', 'Server'), h('span', shared.name)),
      h('div.found', h('strong', 'Minecraft'), h('span', shared.minecraft)),
      h('div.found', h('strong', 'Newest world'), h('span', `${when(shared.at)}, from ${shared.by}, ${size(shared.size)}`)),
      shared.holder && h('div.found', h('strong', 'Running now'), h('span', `at ${shared.holder}`))),
    h('p', 'It always runs on one computer. When you start it here, the newest world is fetched first. When you stop it, your world goes back and a friend can go on.'),
    h('p.hint.warn', 'Only join people you trust. Their plugins run on your computer, and everything on the server is in your hands and theirs.'),
    field('Your name', h('input', { id: 'me', value: draft.me, maxLength: 30, oninput: (e) => change({ me: e.target.value }) }), 'Your friends see it when you run the server.'));
}

/* These are one survival world with one switch more, so alone they need neither a lobby nor a world of their own. */
const SURVIVAL_MODES = { lifesteal: 'hearts', hardcore: 'hardcore', factions: 'factions' };

const pickedKinds = () => (draft.several ? app.state.worldKinds.filter((kind) => draft.kinds[kind.id]) : []);

/** The feature to switch on when such a mode is the only thing chosen; null when there is more than that. */
function onlyMode() {
  const kinds = pickedKinds();
  return !draft.survival && !draft.games && kinds.length === 1 ? SURVIVAL_MODES[kinds[0].id] || null : null;
}

function worldsStep() {
  const choice = (id, name, text, checked, onchange) => h('div.line', h('div', h('strong', name), h('p.help', text)),
    toggle({ id, checked, label: name, onchange: (e) => { onchange(e.target.checked); render(); } }));
  const nothing = !draft.survival && !pickedKinds().length;
  const every = (on) => {
    draft.survival = on || Boolean(draft.world);
    draft.games = on;
    draft.kinds = Object.fromEntries(app.state.worldKinds.filter((kind) => kind.id !== 'survival').map((kind) => [kind.id, on]));
    render();
  };
  return h('div.form',
    allOnOff('modes', every),
    h('div.panel.lines',
      choice('survival', 'Survival', draft.world ? 'Your own world.' : 'Normal Minecraft survival.', draft.survival, (on) => { draft.survival = on || Boolean(draft.world); }),
      // A second survival world is for later, on the Worlds page.
      app.state.worldKinds.filter((kind) => kind.id !== 'survival').map((kind) => choice(`kind-${kind.id}`, kind.name, kind.text, Boolean(draft.kinds[kind.id]), (on) => { draft.kinds[kind.id] = on; })),
      choice('games', 'Minigames and duels', 'Arenas for duels, spleef and more.', draft.games, (on) => { draft.games = on; })),
    h('p.small', nothing ? (draft.games ? 'Minigames need a world next to them: choose at least one.' : 'Choose at least one.')
      : onlyMode() || (draft.survival && !pickedKinds().length && !draft.games) ? 'Only this one: players join straight into it, without a lobby.'
        : 'A lobby is built for you, where everyone arrives and walks to what they want to play.'),
    h('p.small', 'Every world has its own items, rules and features. You add, close and change them later on the Worlds page.'));
}

/* Which features the setup offers: those that work with a switch alone and are not worlds of their own, as Factions is. */
function offered() {
  return app.state.categories.filter((category) => !category.advanced && !category.bot).map((category) => ({
    ...category,
    features: category.features.filter((feature) => !feature.later && feature.id !== 'factions' && !['hearts', 'hardcore'].includes(feature.id) && !(draft.several && feature.id === 'arenas')),
  })).filter((category) => category.features.length);
}

function choose(id, on) {
  const all = new Map(app.state.categories.flatMap((category) => category.features).map((feature) => [feature.id, feature]));
  if (!on) {
    draft.features.delete(id);
    for (const other of [...draft.features]) if (all.get(other).needs?.includes(id)) choose(other, false);
    return;
  }
  const feature = all.get(id);
  for (const other of feature.clashes || []) if (draft.features.has(other)) choose(other, false);
  for (const need of feature.needs || []) choose(need, true);
  draft.features.add(id);
}

function featuresStep() {
  const every = (on) => {
    // Of two that exclude each other, the one already chosen (or else the first) stays.
    if (on) for (const { id, clashes } of offered().flatMap((category) => category.features)) { if (!(clashes || []).some((other) => draft.features.has(other))) choose(id, true); }
    else draft.features.clear();
    render();
  };
  return h('div.form',
    h('p.lead', draft.several ? 'Without these, your worlds play as usual.' : 'Your server starts as plain Minecraft. Switch on a whole group, or open it and choose one by one.'),
    h('p.help', 'Not final: everything can be switched on or off later, for the whole server and for each world on its own.'),
    allOnOff('features', every),
    h('div.modules', offered().map(categoryRow)));
}

/** One group of features, with a switch for all of it unless some of them exclude each other. */
function categoryRow(category) {
  const open = draft.openCategory === category.id;
  const ids = category.features.map((feature) => feature.id);
  const chosen = ids.filter((id) => draft.features.has(id));
  const exclusive = category.features.some((feature) => feature.clashes?.some((other) => ids.includes(other)));
  let all = null;
  if (!exclusive) {
    all = toggle({ id: `all-${category.id}`, checked: chosen.length === ids.length, label: `All of ${category.name}`,
      onchange: (e) => { const on = e.target.checked; ids.forEach((id) => choose(id, on)); render(); } });
    all.indeterminate = chosen.length > 0 && chosen.length < ids.length;
  }
  return h('article.module',
    h('div.line',
      h('button.expand', { id: `category-${category.id}`, 'aria-expanded': String(open), onclick: () => { draft.openCategory = open ? null : category.id; render(); } },
        h('strong', category.name), chosen.length > 0 && h('span.tag.on', `${chosen.length} of ${ids.length} on`), h('span.help', category.text)),
      all),
    open && h('div.settings', category.features.map((feature) => h('label.line.setting',
      h('span', h('b', feature.name), h('span.help', ` ${feature.text}`)),
      toggle({ id: `feature-${feature.id}`, checked: draft.features.has(feature.id), label: feature.name, onchange: (e) => { choose(feature.id, e.target.checked); render(); } })))));
}

// The same rule the main process checks at Install.
const PLAYER_NAME = /^\.?[A-Za-z0-9_]{1,17}$/;
const NAME_PROBLEM = 'A Minecraft name has only letters, numbers and _, without spaces or accents.';

const nameIsBad = (name) => Boolean(name.trim()) && !PLAYER_NAME.test(name.trim());

// The same limits as SERVER_SETTINGS in the main process.
const MAX_PLAYERS = 1_000_000;
const playersIsBad = (value) => !(Number.isInteger(Number(value)) && Number(value) >= 1 && Number(value) <= MAX_PLAYERS);

function playersStep() {
  const bad = nameIsBad(draft.owner);
  const problem = h('span.problem', { id: 'owner-problem', hidden: !bad }, NAME_PROBLEM);
  const tooMany = h('span.problem', { id: 'max-problem', hidden: !playersIsBad(draft.maxPlayers) }, `Enter a whole number from 1 to ${MAX_PLAYERS}.`);
  const memory = h('div', memoryBlock());
  const line = (id, title, text, checked, onchange) => h('label.line', h('span', h('strong', title), h('span.help.block', text)),
    toggle({ id, checked, label: title, onchange }));
  return h('div.form',
    field('Your Minecraft name (the one you play with)', h('input', {
      id: 'owner', value: draft.owner, maxLength: 17, placeholder: 'For example Alex_123', 'aria-invalid': bad ? 'true' : undefined,
      oninput: (e) => {
        change({ owner: e.target.value });
        problem.hidden = !nameIsBad(draft.owner);
        e.target.setAttribute('aria-invalid', String(nameIsBad(draft.owner)));
      },
    }), 'You are the owner: operator, with every command, and already allowed to join.'),
    problem,
    h('div.panel.lines',
      line('whitelist', 'Only people I allow can join', 'Recommended. You add your friends by name on the Players page.', draft.whitelist, (e) => change({ whitelist: e.target.checked })),
      line('online-mode', 'Only Microsoft accounts (online mode)', 'Minecraft checks that everyone is who they say. Off: players without a Microsoft account can join too.', draft.onlineMode,
        (e) => { draft.onlineMode = e.target.checked; render(); }),
      !draft.onlineMode && [
        line('password-login', 'Password login', 'Everyone chooses a password at the first join and types it each time after. You need a code for yours: get it on the Players page after the first start.', draft.passwords,
          (e) => { draft.passwords = e.target.checked; render(); }),
        !draft.passwords && h('p.hint.warn', 'Without passwords anyone can join under anyone’s name, also under yours, and use everything you can.'),
      ],
      line('bedrock', 'Phones and consoles (Bedrock)', 'Players on phones, tablets and the Windows Bedrock edition can join too. Two free add-ons are downloaded. Consoles need extra steps.', draft.bedrock,
        (e) => change({ bedrock: e.target.checked }))),
    field('Most players at once', h('input', {
      id: 'max', type: 'number', min: 1, max: MAX_PLAYERS, value: draft.maxPlayers, 'aria-invalid': playersIsBad(draft.maxPlayers) ? 'true' : undefined,
      oninput: (e) => {
        change({ maxPlayers: e.target.value });
        tooMany.hidden = !playersIsBad(draft.maxPlayers);
        e.target.setAttribute('aria-invalid', String(playersIsBad(draft.maxPlayers)));
        if (!playersIsBad(draft.maxPlayers)) memory.replaceChildren(memoryBlock());
      },
    })),
    tooMany,
    memory,
    field('Difficulty', select({ id: 'difficulty', value: draft.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => change({ difficulty: e.target.value }) })),
    !draft.setup && moderationQuestion());
}

/** The memory, which follows the number of players until the slider is moved. */
function memoryBlock() {
  if (!draft.memoryChosen) draft.memoryMb = memoryFor(draft.maxPlayers).mb;
  if (draft.version && draft.javaFor !== draft.version) {
    const mine = draft;
    mine.javaFor = mine.version;
    mine.java = null;
    call('javaFor', mine.version).then((java) => { mine.java = java; if (app.page === 'setup') render(); }).catch(() => {});
  }
  return memoryField(draft.memoryMb, (value) => { draft.memoryMb = value; draft.memoryChosen = true; }, draft.maxPlayers, { version: draft.version, java: draft.java });
}

function moderationQuestion() {
  const choice = (moderation, title, text) => h('button.choice', {
    type: 'button', id: moderation ? 'moderation-yes' : 'moderation-no', role: 'radio', 'aria-checked': String(draft.moderation === moderation),
    onclick: () => { draft.moderation = moderation; render(); },
  }, h('strong', title), h('span', text));
  return h('div', h('strong', 'Do you want moderation?'),
    h('div.choices', { role: 'radiogroup', 'aria-label': 'Do you want moderation?' },
      choice(true, 'Yes', 'Mute and warn, a chat filter, reports from players, and AutoMod for Discord. Good when strangers can join.'),
      choice(false, 'No', 'Just friends. You can switch it on later on the Features page.')));
}

function botStep() {
  return h('div.form',
    h('p', 'A bot is a helper in your Discord server. What it does for you:'),
    h('ul',
      h('li', 'One chat: what is written in Minecraft shows in Discord, and the other way round.'),
      h('li', 'Your Discord shows who is playing and the address to join.'),
      h('li', 'Tickets, moderation, giveaways and more.')),
    h('p', 'You can also do this later.'),
    draft.bot
      ? h('div',
        h('p.good', `The token works: your bot is ${draft.bot.name}.`),
        h('p', 'Now invite it to your Discord server.'),
        inviteBox((smaller) => call('inviteSetupBot', smaller)))
      : botSteps(draft.token, (token) => change({ token })));
}

function finishStep() {
  // A brought or shared server skips the basics, so the memory is suggested here.
  if (!draft.memoryChosen) draft.memoryMb = memoryFor(draft.maxPlayers).mb;
  if (draft.rootFor !== draft.name) {
    draft.rootFor = draft.name;
    act(null, async () => { draft.root = await call('suggestRoot', draft.name, draft.found?.from || draft.shared?.from); render(); });
  }
  return h('div.form',
    h('p', summary()),
    field('Folder', h('div.row', h('code.path', draft.root || '…'), h('button', {
      type: 'button', id: 'folder', onclick: (event) => act(event, async () => { const chosen = await call('chooseFolder'); if (chosen) { draft.root = chosen; render(); } }),
    }, 'Change')), draft.found ? `Needs about ${size(draft.found.size + 1024 ** 3)} of free space.` : 'Needs about 2 GB of free space.'),
    (draft.found || draft.shared) && memoryBlock(),
    h('label.agree', h('input', { id: 'eula', type: 'checkbox', checked: draft.eula, onchange: (e) => change({ eula: e.target.checked }) }),
      h('span', 'I have read the ', link('eula', 'Minecraft End User License Agreement'), ' and agree to it. Mojang requires this from everyone who runs a server.')),
    h('label.agree', h('input', { id: 'tour', type: 'checkbox', checked: draft.tour, onchange: (e) => change({ tour: e.target.checked }) }),
      h('span', 'Afterwards, walk me through all the settings (recommended).')),
    h('p.small', 'Downloads Paper (papermc.io) and, if needed, Java (adoptium.net or azul.com).'));
}

const chosenKinds = () => (onlyMode() ? [] : pickedKinds());

function summary() {
  if (draft.shared) return `${draft.name}, Minecraft ${draft.version}, shared with your friends.`;
  if (draft.setup) return `${draft.name}, Minecraft ${draft.version}, set up like your friend’s server.`;
  if (draft.found) return `A copy of ${draft.name} with Minecraft ${draft.version}.`;
  const only = onlyMode();
  const plain = SURVIVAL_TYPES.find(([id]) => id === draft.survivalType)[1];
  const worlds = only ? `${app.state.worldKinds.find((kind) => SURVIVAL_MODES[kind.id] === only).name} only`
    : draft.several && (chosenKinds().length || draft.games) ? [draft.survival && 'Survival', ...chosenKinds().map((kind) => kind.name), draft.games && 'Minigames', 'a lobby'].filter(Boolean).join(', ')
      : draft.several || draft.survivalType === 'normal' ? 'one survival world' : `one ${plain} world`;
  const { size: count } = draft.features;
  const more = [draft.world && `your world ${draft.world.name}`, !draft.onlineMode && (draft.passwords ? 'password login' : 'open to any name'), draft.bedrock && 'phones and consoles'].filter(Boolean);
  return `${draft.name}, Minecraft ${draft.version}: ${[worlds, count ? `${count} ${count === 1 ? 'extra' : 'extras'}` : 'no extras', ...more].join(', ')}.`;
}

async function next(event) {
  const step = steps()[draft.step];
  if (step === 'finish') return install(event);
  if (step === 'bot' && draft.token && !draft.bot) {
    // The main process keeps the token until the installation takes it.
    const result = await act(event, () => call('prepareBot', draft.token));
    if (!result) return undefined;
    draft.bot = result.bot;
    draft.token = '';
    if (result.missing.length) notice('warn', `Still switched off on the Bot page: ${result.missing.join(', ')}. The bot can not start without it.`);
    // Stays here, so that the bot gets invited.
    return render(true);
  }
  draft.step++;
  clearProblems();
  return render(true);
}

async function install(event) {
  const { root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, found, features, several, setup, shared, me } = draft;
  const only = onlyMode();
  const { survivalType, world, onlineMode, passwords, bedrock } = draft;
  const type = !several && { lifesteal: 'hearts', hardcore: 'hardcore' }[survivalType];
  const options = {
    onlineMode, passwordLogin: passwords, bedrock, world: world?.folder,
    root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, from: found?.from, games: several && draft.games,
    moderation: found || setup || shared ? undefined : draft.moderation, closeMain: Boolean(several && !draft.survival && !only),
    // A lone mode is chosen first, so that it wins over a feature that does not go with it.
    worlds: chosenKinds().map((kind) => ({ kind: kind.id, name: kind.name })), features: [only || type, ...features].filter(Boolean),
    setup: setup || undefined, shared: shared ? { place: shared.place, me } : undefined,
  };
  if (!(await act(event, async () => { await call('install', options); app.state = await call('state'); return true; }))) return;
  Object.assign(app, { values: {}, heads: {}, history: [], historyAt: 0 });
  const { tour } = draft;
  draft = newDraft();
  if (tour) startTour();
  else go('home');
  notice('ok', 'Everything is installed. Press Start.');
}

function installingPage() {
  const all = draft.shared ? [['fetch', 'The newest world'], ['java', 'Java'], ['paper', 'Paper, the Minecraft server'], ['unpack', 'Everything in its place']]
    : [(draft.found || draft.world) && ['copy', draft.found ? 'Copy of your server' : 'Copy of your world'], ['java', 'Java'], ['paper', 'Paper, the Minecraft server'], ['plugin', 'Cubora'], draft.bedrock && ['addon', 'Phones and consoles']].filter(Boolean);
  const now = all.findIndex(([one]) => one === app.progress?.step);
  return h('section.setup', h('h1', 'Installing'),
    h('p', 'This takes a few minutes.'),
    h('ol.stages', all.map(([, name], i) => h('li', { className: i < now ? 'done' : i === now ? 'now' : '' }, name))),
    workLine(),
    h('div.row', h('button', { id: 'cancel', onclick: () => call('cancel') }, 'Cancel')));
}
