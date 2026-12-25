'use strict';

/* Settings of the whole server that Minecraft or the launcher keeps. */

/** Title, then each setting with its label and, where it helps, a sentence. */
const GROUPS = [
  ['General', {
    motd: ['Name of the server', 'Shown in the server list.'],
    'max-players': ['Most players at once'],
    'server-port': ['Port', 'Leave it at 25565 unless another server uses it.'],
  }],
  ['The game', {
    gamemode: ['Game mode for new players'],
    'force-gamemode': ['Put everyone in that mode at each join'],
    difficulty: ['Difficulty'],
    hardcore: ['Hardcore', 'Who dies can only watch from then on. Always the hardest difficulty.'],
    pvp: ['Players can hurt each other'],
    'allow-flight': ['Allow flying', 'Switch on when a plugin or mod lets players fly, so they are not kicked for it.'],
    'spawn-protection': ['Protected blocks around the spawn', 'Only operators can build there. 0 switches it off.'],
    'generate-structures': ['Villages, temples and other structures', 'Only in land that is made from now on.'],
  }],
  ['Players', {
    'player-idle-timeout': ['Kick after minutes of doing nothing', '0 means never.'],
    'hide-online-players': ['Hide who is on from the server list'],
  }],
  ['Speed', {
    'view-distance': ['View distance', 'How many chunks players see. Lower it when the server is slow.'],
    'simulation-distance': ['Simulation distance', 'How many chunks around players are alive. Lower it when the server is slow.'],
  }],
];

function resourcePackPanel() {
  const { resourcePack, server, busy } = app.state;
  const url = app.values.pack ?? resourcePack?.url ?? '';
  const restart = () => server.state !== 'stopped' && notice('ok', 'Restart the server to use it.');
  const changed = async (event, ...args) => {
    if (!(await act(event, async () => { await call(...args); return true; }))) return false;
    restart();
    return true;
  };
  return h('div.panel', h('h2', 'Resource pack'),
    h('p.help', 'Your own look or sounds. Each player’s game downloads it when joining, so it has to be on the web: paste the direct download link of the zip file, for example from a GitHub release or Dropbox.'),
    h('div.row', h('input', { id: 'pack', type: 'text', placeholder: 'https://…/pack.zip', value: url, oninput: (e) => { app.values.pack = e.target.value; } }),
      h('button', { id: 'pack-save', disabled: Boolean(busy), onclick: async (event) => {
        const ok = await changed(event, 'setResourcePack', app.values.pack ?? url, app.values.packRequired ?? resourcePack?.required ?? false);
        if (ok) { delete app.values.pack; render(); }
      } }, resourcePack ? 'Check again' : 'Use this pack'),
      resourcePack && h('button', { id: 'pack-remove', onclick: async (event) => { if (await changed(event, 'removeResourcePack')) { delete app.values.pack; render(); } } }, 'Remove')),
    h('label.line', h('span', 'Required', h('span.help', ' Who says no to the pack can not join.')),
      toggle({ id: 'pack-required', checked: app.values.packRequired ?? resourcePack?.required ?? false, label: 'Require the resource pack', onchange: async (e) => {
        app.values.packRequired = e.target.checked;
        if (resourcePack && await changed(null, 'requireResourcePack', e.target.checked)) delete app.values.packRequired;
      } })));
}

/** Whether password login is on, or will be at the next start. */
function passwordLoginOn() {
  const waiting = app.state.waitingSettings['login.enabled'];
  const module = app.state.features?.find((one) => one.id === 'login');
  return waiting ? waiting === 'on' : Boolean(module) && isOn(module);
}

/** Minecraft's online mode, and the passwords that take its place when it is off. */
function accountsPanel() {
  const { settings, server } = app.state;
  const checked = settings['online-mode'] !== 'false';
  const passwords = passwordLoginOn();
  const running = server.state !== 'stopped';
  const setPasswords = async (on) => {
    const answer = await act(null, () => call('setPasswordLogin', on));
    if (answer && !answer.ok) notice('warn', answer.text);
    render();
    return Boolean(answer?.ok);
  };
  const setChecked = async (on) => {
    let choice = null;
    if (!on) {
      choice = await askWhich({
        title: 'Switch online mode off?',
        text: 'Minecraft then no longer checks who somebody is. Anyone can join under anyone’s name, also under yours. We recommend password login: everyone chooses a password when they first join, and types it each time after that.',
        choices: [['open', 'Without passwords'], ['passwords', 'Use password login']],
      });
      // Passwords first: if they can't be switched on, the server stays as safe as it was.
      if (!choice || (choice === 'passwords' && !passwords && !(await setPasswords(true)))) { render(); return; }
    }
    if (await act(null, async () => { await call('saveSettings', { 'online-mode': on }); return true; })) {
      notice('ok', running ? 'Saved. Restart the server to use it.' : 'Saved.');
    }
    render();
  };
  return h('div.panel.form', { id: 'accounts' }, h('h2', 'Accounts and passwords'),
    h('label.line', h('span', 'Check Minecraft accounts (online mode)', h('span.help.block', 'Minecraft makes sure that everyone is who they say. Leave it on if all of you can join that way.')),
      toggle({ id: 'online-mode', checked, label: 'Check Minecraft accounts', onchange: (e) => setChecked(e.target.checked) })),
    !checked && !passwords && h('p.hint.warn', 'Anyone can join under anyone’s name, also under an operator’s, and use their things. ',
      h('button.link', { id: 'use-passwords', onclick: () => setPasswords(true) }, 'Switch on password login')),
    (!checked || passwords) && h('label.line', h('span', 'Password login', h('span.help.block', checked
      ? 'Nobody has to log in while accounts are checked, but players can already choose a password with /password.'
      : 'Everyone types their own password in the chat when they join, in the lobby or in your world. Until then they can do nothing. Nobody else sees it.')),
    toggle({ id: 'password-login', checked: passwords, label: 'Password login', onchange: async (e) => {
      const on = e.target.checked;
      if (!on && !checked && !(await confirmFirst({ title: 'Switch password login off?', text: 'Anyone can then join under anyone’s name. The passwords are kept for when you switch it on again.', yes: 'Switch off', danger: true }))) { render(); return; }
      setPasswords(on);
    } })),
    passwords && [
      h('p.help', 'An operator needs a code to choose the first password, so nobody can take the name before them. So does anyone who forgot theirs. You make the code on the ', h('button.link', { onclick: () => go('players') }, 'Players page'), '.'),
      h('p.help', h('b', 'Who can see the passwords? '), 'Nobody can simply read them, not even you: only a scrambled form is saved, and they are kept out of the console and of Discord. But it is saved with the server, so a friend who runs the server too has it on their computer. They could try to guess short passwords, give anyone a new one, or change the server. So let only people you trust run it, and use a password that you use nowhere else.'),
    ]);
}

function settingsPage() {
  const { id, name, settings, limits, memoryMb, restartAfterCrash, server, root, worlds, busy } = app.state;
  const edits = (app.values.edits ||= {});
  const control = (key) => {
    const rule = limits[key];
    const value = edits[key] ?? settings[key];
    const change = (e) => { edits[key] = e.target.value; $('save').disabled = false; };
    if (rule.type === 'switch') return toggle({ id: key, checked: value === 'true', label: key, onchange: (e) => { edits[key] = String(e.target.checked); $('save').disabled = false; } });
    return rule.type === 'choice' ? select({ id: key, value, options: rule.options, onchange: change })
      : h('input', { id: key, type: rule.type === 'number' ? 'number' : 'text', value, min: rule.min, max: rule.type === 'number' ? rule.max : undefined, maxLength: rule.type === 'text' ? rule.max : undefined, oninput: change });
  };
  return h('section', head('Server settings', h('button.primary', {
    id: 'save', disabled: !Object.keys(edits).length,
    onclick: async (event) => {
      const saved = await act(event, async () => { await call('saveSettings', edits); return true; });
      if (!saved) return;
      app.values.edits = {};
      notice('ok', server.state === 'stopped' ? 'Saved.' : 'Saved. Restart the server to use it.');
      render();
    },
  }, 'Save')),
  worlds && h('p.hint', 'These settings count for the whole server. Each world has its own on the ', h('button.link', { onclick: () => go('worlds') }, 'Worlds page'), '.'),
  GROUPS.map(([title, labels]) => h('div.panel.form', h('h2', title),
    Object.entries(labels).filter(([key]) => key in settings && !(worlds && key === 'difficulty'))
      .map(([key, [label, help]]) => (limits[key].type === 'switch'
        ? h('label.line', h('span', label, help && h('span.help.block', help)), control(key))
        : field(label, control(key), help))),
    title === 'Speed' && memoryField(edits.memoryMb ?? memoryMb, (value) => { edits.memoryMb = value; $('save').disabled = false; }, edits['max-players'] ?? settings['max-players']))),
  accountsPanel(),
  resourcePackPanel(),
  h('div.panel.line', h('div', h('strong', 'Start again after a crash'), h('p.help', 'At most twice in 15 minutes.')),
    toggle({ id: 'crash', checked: restartAfterCrash, label: 'Start again after a crash', onchange: (e) => act(null, () => call('saveSettings', { restartAfterCrash: e.target.checked })) })),
  !app.phone && h('div.panel', h('h2', 'Files'), h('p.help', root), h('p.help', 'Add plugins on the ', h('button.link', { onclick: () => go('plugins') }, 'Plugins page'), '.'),
    h('div.row', h('button', { onclick: (event) => act(event, () => call('openFolder', 'server')) }, 'Open server folder'),
      h('button', { onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'Open plugins folder'))),
  !app.phone && h('div.panel.line', h('div', h('strong', 'Take this server off the list'), h('p.help', 'Its folder with the worlds and backups stays on your computer.')),
    h('button', {
      id: 'forget', disabled: server.state !== 'stopped' || Boolean(busy), title: server.state === 'stopped' ? '' : 'Stop the server first',
      onclick: async (event) => {
        if (!(await confirmFirst({ title: `Take ${name} off the list?`, text: `Nothing is deleted. To use it again later, bring it in from ${root}. A connected Discord bot has to be connected again.`, yes: 'Take off the list', danger: true }))) return;
        if (await act(event, async () => { await call('forget', id); return true; })) go(startPage());
      },
    }, 'Take off')),
  updatesPanels());
}
