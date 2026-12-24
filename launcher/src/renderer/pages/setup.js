'use strict';

/* Setting up a server on this computer: a new one, or a copy of one the user already has. */

const newDraft = () => ({
  step: 0, found: null, name: 'My server', several: null, kinds: {}, games: false, features: new Set(), openCategory: null, root: null, rootFor: null, version: null,
  maxPlayers: 10, difficulty: 'normal', whitelist: true, owner: '', memoryMb: null, token: '', bot: null, eula: false, versions: null, versionsError: null,
});
let draft = newDraft();

const STEPS = {
  shape: { title: 'What should it be?', body: shapeStep, ready: () => draft.several !== null && Boolean(draft.name.trim()) },
  found: { title: 'This is what we found', body: foundStep, ready: () => Boolean(draft.name.trim() && draft.version) },
  worlds: { title: 'Which worlds?', body: worldsStep, ready: () => draft.games || Object.values(draft.kinds).some(Boolean) },
  features: { title: 'Add what you like', body: featuresStep, next: () => (draft.features.size ? 'Next' : 'Keep it plain') },
  players: { title: 'Who plays?', body: playersStep, ready: () => !nameIsBad(draft.owner) },
  bot: { title: 'Do you want a Discord bot?', body: botStep, next: () => (draft.bot || draft.token ? 'Next' : 'Skip for now') },
  finish: { title: 'Ready to install', body: finishStep, ready: () => draft.eula && Boolean(draft.version), next: () => 'Install' },
};

const steps = () => (draft.found ? ['found', 'bot', 'finish'] : ['shape', draft.several && 'worlds', 'features', 'players', 'bot', 'finish'].filter(Boolean));

function startSetup(found = null) {
  draft = newDraft();
  if (found) Object.assign(draft, { found, name: found.motd.replace(/§./g, '').trim() || 'My old server' });
  act(null, () => call('dropSetupBot'));
  loadVersions();
  go('setup');
}

async function bringIn(event) {
  const found = await act(event, () => call('chooseServer'));
  if (found) startSetup(found);
}

/** For a server that is brought in, only versions its worlds can be opened with. */
function possibleVersions() {
  const { versions, found } = draft;
  if (!versions) return [];
  const at = found?.version ? versions.versions.indexOf(found.version) : -1;
  if (at >= 0) return versions.versions.slice(0, at + 1);
  const newer = (a, b) => a.localeCompare(b, 'en', { numeric: true }) > 0;
  return found?.version ? versions.versions.filter((one) => newer(one, found.version)) : versions.versions;
}

function loadVersions() {
  const mine = draft;
  mine.versionsError = null;
  call('versions').then((all) => {
    mine.versions = all;
    const possible = possibleVersions();
    // An old server stays on the version it had, so nobody has to change theirs.
    mine.version ||= possible.includes(mine.found?.version) ? mine.found.version : possible.includes(all.recommended) ? all.recommended : possible[0] || null;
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
  button.textContent = step.next?.() || 'Next';
}

const change = (values) => { Object.assign(draft, values); refreshNext(); };

function nameField(help) {
  return field('Name of the server', h('input', { id: 'name', value: draft.name, maxLength: 60, oninput: (e) => change({ name: e.target.value }) }), help);
}

function versionField(help) {
  const { versions, versionsError } = draft;
  const possible = possibleVersions();
  return field('Minecraft version',
    versions && possible.length
      ? select({ id: 'version', value: draft.version, onchange: (e) => change({ version: e.target.value }),
        options: possible.map((v) => [v, v === draft.found?.version ? `${v} (as before)` : v === versions.recommended ? `${v} (recommended)` : versions.early.includes(v) ? `${v} (Paper still unfinished)` : v]) })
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
    h('div.choices', { role: 'radiogroup', 'aria-label': 'One world or several' },
      choice(false, 'One world', 'Normal Minecraft survival, as you know it. You can add things like homes in the next step.'),
      choice(true, 'Several worlds', 'Survival and other game modes, such as Skyblock or Lifesteal, on one server. Players choose in a lobby.')),
    nameField('Shown in the server list. Any text is fine.'),
    versionField('Everyone who joins needs the same version in their Minecraft launcher.'),
    h('p.small', 'You can add more worlds later too.'));
}

function foundStep() {
  const { found } = draft;
  const list = (title, names) => h('div.found', h('strong', title), h('span', names.length ? names.join(', ') : 'none'));
  return h('div.form',
    h('div.panel', list('Worlds', found.worlds), list('Plugins', found.plugins),
      h('div.found', h('strong', 'Minecraft'), h('span', found.version || 'not known')),
      h('div.found', h('strong', 'Size'), h('span', size(found.size))),
      h('p.help', found.folder)),
    found.mods > 0 && h('p.hint.warn', `This server also has ${found.mods} mods. Mods do not run on Paper, so blocks and items from them would be lost in the copy. The old server is not touched.`),
    h('p', 'Turn the old server off before you go on. You get a copy: worlds, plugins, players and settings. ',
      found.hasCubora ? 'Your Cubora settings stay.' : 'Cubora is added to it with every extra switched off, so it plays as before.'),
    nameField('Only for the list in this launcher.'),
    versionField(found.version ? 'A newer version is possible, but its worlds can not go back.' : 'Choose the version the server had, or a newer one. Worlds can not go back to an older one.'));
}

function worldsStep() {
  const { worldKinds } = app.state;
  const blocked = (kind) => kind.clashes?.some((other) => draft.kinds[other]);
  const fixed = (name, text) => h('div.line', h('div', h('strong', name), h('p.help', text)), h('span.tag', 'always'));
  return h('div.form',
    h('div.panel.lines',
      fixed('Survival', 'Normal Minecraft survival.'),
      fixed('Lobby', 'A village where everyone arrives and walks to the world they want. It is built for you.')),
    h('div.panel.lines',
      worldKinds.map((kind) => h('div.line', h('div', h('strong', kind.name), h('p.help', kind.text, blocked(kind) && ' Not together with the other one you chose.')),
        toggle({ id: `kind-${kind.id}`, checked: Boolean(draft.kinds[kind.id]), disabled: blocked(kind), label: kind.name, onchange: (e) => { draft.kinds[kind.id] = e.target.checked; render(); } }))),
      h('div.line', h('div', h('strong', 'Minigames'), h('p.help', 'Arenas for duels, spleef and more, which players enter from the lobby.')),
        toggle({ id: 'games', checked: draft.games, label: 'Minigames', onchange: (e) => { draft.games = e.target.checked; render(); } }))),
    h('p.small', 'Every world has its own items, rules and features. You change them later on the Worlds page.'));
}

/* Which features the setup offers: those that work with a switch alone and are not worlds of their own. */
function offered() {
  return app.state.categories.filter((category) => !category.advanced).map((category) => ({
    ...category,
    features: category.features.filter((feature) => !feature.later && !(draft.several && ['hearts', 'hardcore', 'arenas'].includes(feature.id))),
  }));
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
  return h('div.form',
    h('p.lead', draft.several ? 'Without these, the survival world is plain Minecraft.' : 'Your server starts as plain Minecraft. Switch on a group, or open it and choose one by one.'),
    h('div.modules', offered().map((category) => {
      const open = draft.openCategory === category.id;
      const chosen = category.features.filter((feature) => draft.features.has(feature.id));
      // Game modes are too different for one switch.
      const picks = category.features.filter((feature) => feature.pick);
      return h('article.module',
        h('div.line',
          h('button.expand', { id: `category-${category.id}`, 'aria-expanded': String(open), onclick: () => { draft.openCategory = open ? null : category.id; render(); } },
            h('strong', category.name), chosen.length > 0 && h('span.tag.on', `${chosen.length} on`), h('span.help', category.text)),
          picks.length > 0 && toggle({ id: `all-${category.id}`, checked: chosen.length > 0, label: category.name,
            onchange: (e) => { const on = e.target.checked; (on ? picks : chosen).forEach((feature) => choose(feature.id, on)); render(); } })),
        open && h('div.settings', category.features.map((feature) => h('label.line.setting',
          h('span', h('b', feature.name), h('span.help', ` ${feature.text}`)),
          toggle({ id: `feature-${feature.id}`, checked: draft.features.has(feature.id), label: feature.name, onchange: (e) => { choose(feature.id, e.target.checked); render(); } })))));
    })),
    h('p.small', 'Everything can be switched on or off later.'));
}

// The same rule the main process checks at Install.
const PLAYER_NAME = /^\.?[A-Za-z0-9_]{1,17}$/;
const NAME_PROBLEM = 'A Minecraft name has only letters, numbers and _, without spaces or accents.';

const nameIsBad = (name) => Boolean(name.trim()) && !PLAYER_NAME.test(name.trim());

function playersStep() {
  const bad = nameIsBad(draft.owner);
  const problem = h('span.problem', { id: 'owner-problem', hidden: !bad }, NAME_PROBLEM);
  return h('div.form',
    field('Your Minecraft name (the one you play with)', h('input', {
      id: 'owner', value: draft.owner, maxLength: 17, placeholder: 'Optional, for example Alex_123', 'aria-invalid': bad ? 'true' : undefined,
      oninput: (e) => {
        change({ owner: e.target.value });
        problem.hidden = !nameIsBad(draft.owner);
        e.target.setAttribute('aria-invalid', String(nameIsBad(draft.owner)));
      },
    }), 'You become the operator, so you can use every command in the game.'),
    problem,
    field('Most players at once', h('input', { id: 'max', type: 'number', min: 1, max: 500, value: draft.maxPlayers, oninput: (e) => change({ maxPlayers: e.target.value }) })),
    field('Difficulty', select({ id: 'difficulty', value: draft.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => change({ difficulty: e.target.value }) })),
    h('div.line', h('div', h('strong', 'Only people I allow can join'), h('p.help', 'Recommended. You add your friends by name on the Players page.')),
      toggle({ id: 'whitelist', checked: draft.whitelist, label: 'Only people I allow can join', onchange: (e) => change({ whitelist: e.target.checked }) })));
}

function botStep() {
  return h('div',
    h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. You can also do this later.'),
    draft.bot
      ? h('p.good', `Connected to ${draft.bot.name}. You invite it to your Discord after the installation.`)
      : botSteps(draft.token, (token) => change({ token })));
}

function finishStep() {
  // Follows the number of players until the slider is moved.
  if (!draft.memoryChosen) draft.memoryMb = memoryFor(draft.maxPlayers).mb;
  if (draft.rootFor !== draft.name) {
    draft.rootFor = draft.name;
    act(null, async () => { draft.root = await call('suggestRoot', draft.name, draft.found?.from); render(); });
  }
  return h('div.form',
    h('p', summary()),
    field('Folder', h('div.row', h('code.path', draft.root || '…'), h('button', {
      type: 'button', id: 'folder', onclick: (event) => act(event, async () => { const chosen = await call('chooseFolder'); if (chosen) { draft.root = chosen; render(); } }),
    }, 'Change')), draft.found ? `Needs about ${size(draft.found.size + 1024 ** 3)} of free space.` : 'Needs about 2 GB of free space, and more as the world grows.'),
    memoryField(draft.memoryMb, (value) => { draft.memoryMb = value; draft.memoryChosen = true; }, draft.maxPlayers),
    h('label.agree', h('input', { id: 'eula', type: 'checkbox', checked: draft.eula, onchange: (e) => change({ eula: e.target.checked }) }),
      h('span', 'I have read the ', link('eula', 'Minecraft End User License Agreement'), ' and agree to it. Mojang requires this from everyone who runs a server.')),
    h('p.small', 'The launcher downloads Paper from papermc.io and, if this computer has no fitting Java, Eclipse Temurin from adoptium.net.'));
}

const chosenKinds = () => (draft.several ? app.state.worldKinds.filter((kind) => draft.kinds[kind.id]) : []);

function summary() {
  if (draft.found) return `A copy of ${draft.name} with Minecraft ${draft.version}.`;
  const worlds = draft.several ? ['Survival', ...chosenKinds().map((kind) => kind.name), draft.games && 'Minigames', 'a lobby'].filter(Boolean).join(', ') : 'one survival world';
  const { size: count } = draft.features;
  return `${draft.name}, Minecraft ${draft.version}: ${worlds}, ${count ? `${count} ${count === 1 ? 'extra' : 'extras'}` : 'no extras'}.`;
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
  }
  draft.step++;
  clearProblems();
  return render(true);
}

async function install(event) {
  const { root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, found, features, several } = draft;
  const options = {
    root, version, memoryMb, name, maxPlayers, difficulty, whitelist, owner, eula, from: found?.from, games: several && draft.games,
    worlds: chosenKinds().map((kind) => ({ kind: kind.id, name: kind.name })), features: [...features],
  };
  if (!(await act(event, async () => { await call('install', options); app.state = await call('state'); return true; }))) return;
  Object.assign(app, { values: {}, heads: {}, history: [], historyAt: 0 });
  draft = newDraft();
  go('home');
  notice('ok', 'Everything is installed. Press Start.');
}

function installingPage() {
  const all = [draft.found && ['copy', 'Copy of your server'], ['java', 'Java'], ['paper', 'Paper, the Minecraft server'], ['plugin', 'Cubora']].filter(Boolean);
  const now = all.findIndex(([one]) => one === app.progress?.step);
  return h('section.setup', h('h1', 'Installing'),
    h('p', 'This takes a few minutes, depending on your internet connection.'),
    h('ol.stages', all.map(([, name], i) => h('li', { className: i < now ? 'done' : i === now ? 'now' : '' }, name))),
    h('div.row', h('button', { id: 'cancel', onclick: () => call('cancel') }, 'Cancel')));
}
