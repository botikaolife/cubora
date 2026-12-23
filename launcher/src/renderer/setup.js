'use strict';

/* The first screens: where to run Cubora, and setting up a server on this computer. */

const draft = {
  step: 0, root: null, version: null, style: 'friends', motd: 'A Cubora server', maxPlayers: 10, difficulty: 'normal',
  whitelist: true, owner: '', memoryMb: null, token: '', bot: null, eula: false, versions: null, versionsError: null,
};

function loadVersions() {
  draft.versionsError = null;
  call('versions').then((found) => {
    draft.versions = found;
    draft.version ||= found.recommended;
  }).catch((error) => { draft.versionsError = error.message; }).finally(render);
}

function welcomePage() {
  return h('section.welcome',
    h('img.logo', { src: 'logo.svg', alt: '' }),
    h('h1', 'Run your own Minecraft server with friends'),
    h('p.lead', 'Where should it run?'),
    h('div.choices',
      h('button.choice', { id: 'choose-own', onclick: () => { app.page = 'setup'; loadVersions(); render(); } },
        h('strong', 'On this computer'),
        h('span', 'The launcher downloads and sets up everything. Free. The server and the bot are on while the launcher is open.')),
      h('button.choice', { id: 'choose-host', onclick: () => go('hosting') },
        h('strong', 'At a hosting provider'),
        h('span', 'You have, or want, a server at a hosting company. You only need the plugin.'))),
    h('p.small', 'Cubora is open source. ', link('project', 'Look at the project')),
    h('p.small', 'Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'));
}

const STEPS = [
  { title: 'What kind of server?', body: styleStep },
  { title: 'Who plays?', body: playersStep },
  { title: 'Do you want the Discord bot?', body: botStep },
  { title: 'Ready to install', body: finishStep },
];

function setupPage() {
  if (app.state.busy === 'install') return installingPage();
  const step = STEPS[draft.step];
  const last = draft.step === STEPS.length - 1;
  return h('section.setup',
    h('p.small', `Step ${draft.step + 1} of ${STEPS.length}`),
    h('h1', step.title),
    step.body(),
    h('div.row.end.actions',
      h('button', { onclick: () => { if (draft.step) draft.step--; else app.page = 'welcome'; render(true); } }, 'Back'),
      last
        ? h('button.primary', { id: 'install', disabled: !draft.eula || !draft.version, onclick: install }, 'Install')
        : h('button.primary', { id: 'next', disabled: draft.step === 1 && nameIsBad(draft.owner), onclick: (event) => next(event) }, draft.step === 2 && !draft.bot ? 'Skip for now' : 'Next')));
}

function styleStep() {
  const { versions } = draft;
  return h('div',
    h('div.styles', { role: 'radiogroup', 'aria-label': 'Server style' }, app.state.styles.map((style) => h('button.style', {
      role: 'radio', 'aria-checked': String(style.id === draft.style), id: `style-${style.id}`,
      onclick: () => { draft.style = style.id; render(); },
    }, h('strong', style.name), h('span', style.text)))),
    h('p.small', 'This is only a starting point. Every feature can be switched on or off later.'),
    field('Minecraft version',
      versions
        ? select({ id: 'version', value: draft.version, onchange: (e) => { draft.version = e.target.value; },
          options: versions.versions.map((v) => [v, v === versions.recommended ? `${v} (recommended)` : versions.early.includes(v) ? `${v} (Paper still unfinished)` : v]) })
        : draft.versionsError
          ? h('span', `${draft.versionsError} `, h('button.link', { onclick: () => { loadVersions(); render(); } }, 'Try again'))
          : h('span', 'Looking up versions…'),
      'Everyone who joins needs the same version in their Minecraft launcher.'));
}

// The same rule the main process checks at Install.
const PLAYER_NAME = /^\.?[A-Za-z0-9_]{1,17}$/;
const NAME_PROBLEM = 'A Minecraft name has only letters, numbers and _, without spaces or accents.';

const nameIsBad = (name) => Boolean(name.trim()) && !PLAYER_NAME.test(name.trim());

function playersStep() {
  const bad = nameIsBad(draft.owner);
  const problem = h('span.problem', { id: 'owner-problem', hidden: !bad }, NAME_PROBLEM);
  return h('div.form',
    h('h2', 'You'),
    field('Your Minecraft name (the one you play with)', h('input', {
      id: 'owner', value: draft.owner, maxLength: 17, placeholder: 'Optional, for example Alex_123', 'aria-invalid': bad ? 'true' : undefined,
      oninput: (e) => {
        draft.owner = e.target.value;
        const wrong = nameIsBad(draft.owner);
        problem.hidden = !wrong;
        e.target.setAttribute('aria-invalid', String(wrong));
        $('next').disabled = wrong;
      },
    }), 'You become the operator, so you can use every command in the game.'),
    problem,
    h('h2', 'Your server'),
    field('Name of the server', h('input', { id: 'motd', value: draft.motd, maxLength: 120, oninput: (e) => { draft.motd = e.target.value; } }), 'Shown in the server list. Any text is fine here.'),
    field('Most players at once', h('input', { id: 'max', type: 'number', min: 1, max: 500, value: draft.maxPlayers, oninput: (e) => { draft.maxPlayers = e.target.value; } })),
    field('Difficulty', select({ id: 'difficulty', value: draft.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => { draft.difficulty = e.target.value; } })),
    h('div.line', h('div', h('strong', 'Only people I allow can join'), h('p.help', 'Recommended. You add your friends by name on the Players page.')),
      toggle({ id: 'whitelist', checked: draft.whitelist, label: 'Only people I allow can join', onchange: (e) => { draft.whitelist = e.target.checked; } })));
}

function botSteps(value, oninput) {
  return h('ol.steps',
    h('li', 'Open the ', link('discordApps', 'Discord Developer Portal'), ', press ', h('b', 'New Application'), ' and give it a name.'),
    h('li', 'On its ', h('b', 'Bot'), ' page switch on ', h('b', 'Server Members Intent'), ' and ', h('b', 'Message Content Intent'), ', then save.'),
    h('li', 'On the same page press ', h('b', 'Reset Token'), ', copy the token and paste it here:',
      h('input', { id: 'token', type: 'password', autocomplete: 'off', placeholder: 'Bot token', value, oninput: (e) => oninput(e.target.value) }),
      h('span.help', 'The token is the password of your bot. It is stored on this computer and only sent to Discord. Never show it to anyone: the bot is invited as Administrator, so whoever has the token can do anything on your Discord server.')));
}

function botStep() {
  return h('div',
    h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. You can also do this later.'),
    draft.bot
      ? h('p.good', `Connected to ${draft.bot.name}. You invite it to your Discord after the installation.`)
      : botSteps(draft.token, (token) => { draft.token = token; $('next').textContent = token ? 'Next' : 'Skip for now'; }));
}

function finishStep() {
  const { memory, suggestedRoot } = app.state;
  draft.root ||= app.state.root || suggestedRoot;
  draft.memoryMb ||= memory.suggested;
  return h('div.form',
    field('Folder', h('div.row', h('code.path', draft.root), h('button', {
      type: 'button', onclick: (event) => act(event, async () => { const chosen = await call('chooseFolder'); if (chosen) { draft.root = chosen; render(); } }),
    }, 'Change')), 'Needs about 2 GB of free space, and more as the world grows.'),
    memoryField(draft.memoryMb, (value) => { draft.memoryMb = value; }),
    h('label.agree', h('input', { id: 'eula', type: 'checkbox', checked: draft.eula, onchange: (e) => { draft.eula = e.target.checked; render(); } }),
      h('span', 'I have read the ', link('eula', 'Minecraft End User License Agreement'), ' and agree to it. Mojang requires this from everyone who runs a server.')),
    h('p.small', 'The launcher downloads Paper from papermc.io and, if this computer has no fitting Java, Eclipse Temurin from adoptium.net.'));
}

function memoryField(value, change) {
  const { memory } = app.state;
  const output = h('output', gigabytes(value));
  return field('Memory for the server', h('div.row',
    h('input', { id: 'memory', type: 'range', min: memory.min, max: memory.max, step: 512, value,
      oninput: (e) => { change(Number(e.target.value)); output.textContent = gigabytes(Number(e.target.value)); } }), output),
  `This computer has ${gigabytes(Math.round(memory.total / 512) * 512)}. Minecraft itself, if you play on this computer too, needs about 4 GB.`);
}

async function next(event) {
  if (draft.step === 2 && draft.token && !draft.bot) {
    const found = await act(event, async () => {
      // Kept at once: the installation takes it from there.
      const result = await call('connectBot', draft.token);
      return result;
    });
    if (!found) return;
    draft.bot = found.bot;
    draft.token = '';
    if (found.missing.length) notice('warn', `Still switched off on the Bot page: ${found.missing.join(', ')}. The bot can not start without it.`);
  }
  draft.step++;
  clearProblems();
  render(true);
}

function install(event) {
  act(event, async () => {
    const { root, version, style, memoryMb, motd, maxPlayers, difficulty, whitelist, owner, eula } = draft;
    await call('install', { root, version, style, memoryMb, motd, maxPlayers, difficulty, whitelist, owner, eula });
    go('home');
    notice('ok', 'Everything is installed. Press Start.');
  });
}

function installingPage() {
  return h('section.setup', h('h1', 'Installing'),
    h('p', 'This takes a few minutes, depending on your internet connection.'),
    h('ol.stages', [['java', 'Java'], ['paper', 'Paper, the Minecraft server'], ['plugin', 'Cubora']].map(([step, name], i, all) => {
      const now = all.findIndex(([one]) => one === app.progress?.step);
      return h('li', { className: i < now ? 'done' : i === now ? 'now' : '' }, name);
    })),
    h('div.row', h('button', { onclick: () => call('cancel') }, 'Cancel')));
}
