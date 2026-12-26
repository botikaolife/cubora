'use strict';

/* Setting up a server on this computer: a new one, a copy of one the user already has, or something from a friend. */

const newDraft = () => ({
  step: 0, survivalType: 'normal', main: 'survival', mainName: '', wantBot: null, language: 'en', world: null, onlineMode: true, passwords: true, bedrock: false, java: null, javaFor: null, found: null, setup: null, shared: null, me: '', name: 'My server', several: false, survival: false, kinds: {}, games: false, moderation: null, keepInventory: null, nether: true, end: true, unlocks: false, features: new Set(), openCategory: null, root: null, rootFor: null, version: null,
  maxPlayers: 10, difficulty: 'normal', whitelist: true, owner: '', memoryMb: null, token: '', bot: null, eula: false, versions: null, versionsError: null,
});
let draft = newDraft();

// Longer names are cut off in Minecraft's server list.
const NAME_MAX = 32;

const STEPS = {
  shape: { title: 'What do you want to play?', body: shapeStep, ready: () => Boolean(draft.name.trim()) },
  found: { title: 'This is what we found', body: foundStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  received: { title: 'This is what you get', body: receivedStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  turns: { title: 'Run this server in turns', body: turnsStep, ready: () => Boolean(draft.me.trim()) },
  worlds: { title: 'Which other worlds?', body: worldsStep, ready: () => hasMore() },
  features: { title: 'Add what you like', body: featuresStep, next: () => (draft.features.size ? 'Next' : 'Keep it plain') },
  players: { title: 'Server basics', body: playersStep, ready: () => !nameIsBad(draft.owner) && !playersIsBad(draft.maxPlayers) && (Boolean(draft.setup) || (draft.moderation !== null && draft.keepInventory !== null)) },
  bot: { title: 'Do you want a Discord bot?', body: botStep, ready: () => Boolean(draft.bot) || draft.wantBot !== true || Boolean(draft.token), next: () => (draft.bot ? 'Next' : draft.wantBot ? 'Check the token' : 'Skip for now') },
  finish: { title: 'Ready to install', body: finishStep, ready: () => draft.eula && Boolean(draft.version), next: () => 'Install' },
};

const steps = () => (draft.found ? ['found', 'bot', 'finish'] : draft.shared ? ['turns', 'finish'] : draft.setup ? ['received', 'players', 'bot', 'finish'] : ['shape', draft.several && 'worlds', 'features', 'players', 'bot', 'finish'].filter(Boolean));

function startSetup(found = null) {
  draft = newDraft();
  draft.owner = app.state.lastOwner || '';
  draft.language = app.state.app.language || 'en';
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

/* Survival with a switch more is chosen as a kind of survival, so these are not offered as a main world of their own. */
const PART_OF_SURVIVAL = ['survival', 'lifesteal', 'hardcore', 'factions'];

function shapeStep() {
  const mains = [{ id: 'survival', name: 'Survival', text: 'Normal Minecraft, like a world you play with friends. Pick this if you are not sure.' },
    ...app.state.worldKinds.filter((kind) => !PART_OF_SURVIVAL.includes(kind.id))];
  const pickMain = (id) => {
    draft.main = id;
    delete draft.kinds[id];
    if (id === 'survival') draft.survival = false;
    else {
      draft.world = null;
      draft.survivalType = 'normal';
    }
    render();
  };
  const own = mainKind();
  return h('div.form',
    h('div.field', h('span.label', 'Main world'),
      h('div.types', { role: 'radiogroup', 'aria-label': 'Main world' }, mains.map((kind) => h('button.card', {
        type: 'button', id: `main-${kind.id}`, role: 'radio', 'aria-checked': String(draft.main === kind.id), onclick: () => pickMain(kind.id),
      }, h('strong', kind.name), h('span.help', kind.text))))),
    !own && !draft.several && survivalTypes('setup-type', draft.survivalType, (type) => { draft.survivalType = type; render(); }),
    (own || draft.several) && field('Name of the main world', h('input', {
      id: 'main-name', value: draft.mainName, maxLength: NAME_MAX, placeholder: own ? own.name : 'Survival', oninput: (e) => change({ mainName: e.target.value }),
    }), 'Players see it in the game. Leave it empty to keep this one.'),
    h('div.panel.lines',
      h('label.line', h('span', h('strong', 'More worlds'), h('span.help.block', 'Add other game modes and minigames, with a lobby where players choose. You pick them next.')),
        toggle({ id: 'more-worlds', checked: draft.several, label: 'More worlds', onchange: (e) => { draft.several = e.target.checked; render(); } })),
      h('div.line', h('div', h('strong', 'Everything at once'), h('p.help', everythingIsOn()
        ? 'All game modes, minigames, extras and moderation are chosen. The first start takes a few minutes longer.'
        : 'Every game mode, minigame and extra, and moderation. You can still take things out in the next steps.')),
        h('button', { type: 'button', id: 'everything', onclick: () => everything(!everythingIsOn()) }, everythingIsOn() ? 'Turn it all off' : 'Turn everything on'))),
    nameField(`What your friends see in their server list. Up to ${NAME_MAX} letters.`),
    versionField('Everyone who joins needs the same version in their Minecraft launcher.'),
    languageField(),
    !own && h('div.field', h('span.label', 'Your own world (optional)'),
      worldPicker(draft.world, (world) => {
        draft.world = world;
        if (!possibleVersions().includes(draft.version)) draft.version = possibleVersions()[0] || null;
        render();
      }),
      h('span.help', draft.world ? (draft.several ? 'It becomes the Survival world. The original is not touched.' : 'Your server starts in this world. The original is not touched.')
        : 'A world you already have, as a folder or a zip. Leave it empty for a new one.')),
    h('p.small', 'Not final: you can add game modes and worlds later too.'));
}

/** What players read in the game. The list is the launcher's: both come from the same translations. */
function languageField() {
  const { languages } = app.state;
  return field('Language in the game',
    select({ id: 'server-language', value: draft.language, options: languages.map((one) => [one.id, one.name]), onchange: (e) => change({ language: e.target.value }) }),
    h('span', 'Looking for your language? ', link('translating', 'Translate it'), ', it takes ', link('translationFile', 'one simple file'), '.'));
}

function everythingIsOn() {
  return draft.several && draft.games && otherKinds().every((kind) => draft.kinds[kind.id]) && draft.moderation === true;
}

function everything(on) {
  Object.assign(draft, { several: on, games: on, survival: on && draft.main !== 'survival', moderation: on ? true : null });
  draft.kinds = Object.fromEntries(otherKinds().map((kind) => [kind.id, on]));
  if (on) draft.survivalType = 'normal';
  chooseAll(on);
  render();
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

/** The main world when it is not survival, else null. */
const mainKind = () => app.state.worldKinds.find((kind) => kind.id === draft.main && draft.main !== 'survival') || null;

/* What can be added beside the main world. A second survival world is for later, on the Worlds page. */
const otherKinds = () => app.state.worldKinds.filter((kind) => kind.id !== 'survival' && kind.id !== draft.main);

const pickedKinds = () => (draft.several ? otherKinds().filter((kind) => draft.kinds[kind.id]) : []);

/** Whether the server's first world, which is survival, stays open. */
const hasSurvival = () => draft.main === 'survival' || (draft.several && draft.survival);

const hasMore = () => pickedKinds().length > 0 || draft.games || (draft.main !== 'survival' && draft.survival);

/** One world that is not survival: players join straight into it, without a lobby. */
const alone = () => Boolean(mainKind()) && !(draft.several && hasMore());

function worldsStep() {
  const choice = (id, name, text, checked, onchange) => h('div.line', h('div', h('strong', name), h('p.help', text)),
    toggle({ id, checked, label: name, onchange: (e) => { onchange(e.target.checked); render(); } }));
  const every = (on) => {
    draft.survival = on && draft.main !== 'survival';
    draft.games = on;
    draft.kinds = Object.fromEntries(otherKinds().map((kind) => [kind.id, on]));
    render();
  };
  return h('div.form',
    h('p.lead', `Your main world is ${mainKind()?.name || 'Survival'}. What else should there be?`),
    allOnOff('modes', every),
    h('div.panel.lines',
      mainKind() && choice('survival', 'Survival', 'Normal Minecraft survival.', draft.survival, (on) => { draft.survival = on; }),
      otherKinds().map((kind) => choice(`kind-${kind.id}`, kind.name, kind.text, Boolean(draft.kinds[kind.id]), (on) => { draft.kinds[kind.id] = on; })),
      choice('games', 'Minigames and duels', 'Arenas for duels, spleef and more.', draft.games, (on) => { draft.games = on; })),
    h('p.small', hasMore() ? 'A lobby is built for you, where everyone arrives and walks to what they want to play.' : 'Choose at least one, or go back and switch off More worlds.'),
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

/** Of two that exclude each other, the one already chosen (or else the first) stays. */
function chooseAll(on) {
  if (!on) draft.features.clear();
  else for (const { id, clashes } of offered().flatMap((category) => category.features)) { if (!(clashes || []).some((other) => draft.features.has(other))) choose(id, true); }
}

function featuresStep() {
  const every = (on) => { chooseAll(on); render(); };
  return h('div.form',
    h('p.lead', draft.several ? 'Without these, your worlds play as usual.' : 'Your server starts as plain Minecraft. Switch on a whole group, or open it and choose one by one.'),
    h('p.help', 'Not final: everything can be switched on or off later, for the whole server and for each world on its own.'),
    thingsToTry((feature) => toggle({ id: `try-${feature.id}`, checked: draft.features.has(feature.id), label: feature.name, onchange: (e) => { choose(feature.id, e.target.checked); render(); } })),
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
      line('online-mode', 'Only Microsoft accounts may join', MICROSOFT_HELP, draft.onlineMode,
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
    !draft.setup && mainRulesQuestion(),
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

/** The choices every group argues about. They count for all worlds of the server but Manhunt. */
function mainRulesQuestion() {
  const choice = (keep, title, text) => h('button.choice', {
    type: 'button', id: keep ? 'keep-yes' : 'keep-no', role: 'radio', 'aria-checked': String(draft.keepInventory === keep),
    onclick: () => { draft.keepInventory = keep; render(); },
  }, h('strong', title), h('span', text));
  const line = (id, title, text, key) => h('label.line', h('span', h('strong', title), h('span.help.block', text)),
    toggle({ id, checked: draft[key], label: title, onchange: (e) => change({ [key]: e.target.checked }) }));
  return h('div', h('strong', 'Keep inventory: what happens when you die?'),
    h('div.choices', { role: 'radiogroup', 'aria-label': 'Keep inventory: what happens when you die?' },
      choice(true, 'Keep inventory', 'Everyone keeps their items and XP. Also in Skyblock and One Block.'),
      choice(false, 'Drop items', 'Normal Minecraft: your items fall where you died.')),
    h('div.panel.lines',
      line('nether-open', 'The Nether is open', 'Off: nobody can go there until you open it.', 'nether'),
      line('end-open', 'The End is open', 'Off: nobody can go there until you open it.', 'end'),
      line('unlocks', 'Gear unlocks by day', 'Iron at once, diamond on day 3, netherite on day 7, the elytra on day 10. So nobody is far ahead of the others.', 'unlocks')),
    h('p.small', 'All of this can be changed later on the Features page, for one world on the Worlds page, or in the game with /keepinventory.'));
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
  if (draft.bot) {
    return h('div.form',
      h('p.good', `The token works: your bot is ${draft.bot.name}.`),
      h('p', 'Now invite it to your Discord server.'),
      inviteBox((smaller) => call('inviteSetupBot', smaller)));
  }
  const choice = (wanted, id, title, text) => h('button.choice', {
    type: 'button', id, role: 'radio', 'aria-checked': String(draft.wantBot === wanted), onclick: () => { draft.wantBot = wanted; render(); },
  }, h('strong', title), h('span', text));
  return h('div.form',
    h('p.lead', 'A bot connects your Discord server with the game: one shared chat, who is playing and how to join, tickets and moderation.'),
    h('div.choices', { role: 'radiogroup', 'aria-label': 'Do you want a Discord bot?' },
      choice(true, 'bot-yes', 'Set it up now', 'About five minutes. Five small steps on Discord’s website.'),
      choice(false, 'bot-no', 'Not now', 'You can do it any time on the Discord bot page.')),
    draft.wantBot && botSteps(draft.token, (token) => change({ token })));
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
    h('p.small', 'Downloads Paper (papermc.io) and, if needed, Java (adoptium.net or azul.com).'));
}

/** The worlds to make: the main one first, when it is not survival. */
function chosenWorlds() {
  const main = mainKind();
  return [...(main ? [{ kind: main.id, name: draft.mainName.trim() || main.name }] : []), ...pickedKinds().map((kind) => ({ kind: kind.id, name: kind.name }))];
}

function summary() {
  if (draft.shared) return `${draft.name}, Minecraft ${draft.version}, shared with your friends.`;
  if (draft.setup) return `${draft.name}, Minecraft ${draft.version}, set up like your friend’s server.`;
  if (draft.found) return `A copy of ${draft.name} with Minecraft ${draft.version}.`;
  const plain = SURVIVAL_TYPES.find(([id]) => id === draft.survivalType)[1];
  const main = mainKind();
  const worlds = alone() ? `${main.name} only`
    : draft.several && hasMore() ? [main?.name, hasSurvival() && 'Survival', ...pickedKinds().map((kind) => kind.name), draft.games && 'Minigames', 'a lobby'].filter(Boolean).join(', ')
      : draft.survivalType === 'normal' ? 'one survival world' : `one ${plain} world`;
  const { size: count } = draft.features;
  const more = [draft.keepInventory && 'keep inventory', !draft.nether && 'no Nether', !draft.end && 'no End', draft.unlocks && 'gear by day', draft.world && `your world ${draft.world.name}`, !draft.onlineMode && (draft.passwords ? 'password login' : 'open to any name'), draft.bedrock && 'phones and consoles'].filter(Boolean);
  return `${draft.name}, Minecraft ${draft.version}: ${[worlds, count ? `${count} ${count === 1 ? 'extra' : 'extras'}` : 'no extras', ...more].join(', ')}.`;
}

async function next(event) {
  const step = steps()[draft.step];
  if (step === 'finish') return install(event);
  if (step === 'bot' && draft.wantBot && draft.token && !draft.bot) {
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
  const { survivalType, world, onlineMode, passwords, bedrock, language, mainName, wantBot, keepInventory, nether, end, unlocks } = draft;
  const type = !several && { lifesteal: 'hearts', hardcore: 'hardcore' }[survivalType];
  const options = {
    onlineMode, passwordLogin: passwords, bedrock, world: world?.folder,
    root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, from: found?.from, games: several && draft.games,
    moderation: found || setup || shared ? undefined : draft.moderation, closeMain: !hasSurvival(),
    noLobby: alone(), mainName: draft.main === 'survival' && several ? mainName.trim() : '',
    language: found || setup || shared ? undefined : language,
    rules: found || setup || shared ? undefined : { keepInventory, nether, end, unlocks },
    // The kind of survival is chosen first, so that it wins over a feature that does not go with it.
    worlds: chosenWorlds(), features: [type, ...features].filter(Boolean),
    setup: setup || undefined, shared: shared ? { place: shared.place, me } : undefined,
  };
  // A bot that was checked and then turned down is not wanted.
  if (wantBot === false) await act(null, () => call('dropSetupBot'));
  if (!(await act(event, async () => { await call('install', options); app.state = await call('state'); return true; }))) return;
  Object.assign(app, { values: {}, heads: {}, history: [], historyAt: 0 });
  draft = newDraft();
  if (app.state.servers.length === 1) offerTour(); // once, after the first server
  go('home');
  // A new server starts by itself. One that was brought in or is shared waits: its old place may still be running it.
  const starts = !found && !shared;
  notice('ok', starts ? 'Everything is installed. The server is starting.' : 'Everything is installed. Press Start.');
  if (starts) await startServer({ currentTarget: null });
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
