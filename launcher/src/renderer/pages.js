'use strict';

/* The pages of an installed server. Each function returns what the page shows for app.state. */

const STATES = { stopped: 'Off', starting: 'Starting', running: 'On', stopping: 'Stopping' };

function head(title, ...actions) {
  return h('header.head', h('h1', title), h('div.row', actions));
}

function powerButtons() {
  const { state, stuck } = app.state.server;
  if (state === 'stopped') return [h('button.primary.big', { id: 'start', disabled: Boolean(app.state.busy), onclick: (event) => act(event, () => call('start')) }, 'Start')];
  if (state === 'running') {
    return [
      h('button.big', { id: 'restart', onclick: (event) => act(event, () => call('restart')) }, 'Restart'),
      h('button.big', { id: 'stop', onclick: (event) => act(event, () => call('stop')) }, 'Stop'),
    ];
  }
  if (stuck) {
    return [h('button.danger.big', {
      onclick: async (event) => {
        if (await confirmFirst({ title: 'End the server by force?', text: 'It has not stopped by itself. Whatever was built in the last minutes may be lost.', yes: 'End it', danger: true })) act(event, () => call('kill'));
      },
    }, 'Force stop')];
  }
  return state === 'starting' ? [h('button.big', { onclick: (event) => act(event, () => call('stop')) }, 'Cancel')] : [];
}

function homePage() {
  const { server, settings, paper, bot, addresses, whitelist, waiting, features } = app.state;
  const on = server.state === 'running';
  const todo = [
    !bot && ['Connect your Discord bot', 'discord'],
    settings['white-list'] === 'true' && whitelist.length < 2 && ['Allow your friends to join', 'players'],
    ['See how friends reach your server', 'join'],
  ].filter(Boolean);
  return h('section',
    h('div.hero', { className: `hero ${server.state}` },
      h('div', h('p.state', h('i.dot'), STATES[server.state]),
        h('h1', settings.motd || 'Minecraft server'),
        h('p', `Minecraft ${paper.version}`, on && [' · on for ', h('span', { id: 'uptime' }, duration(Date.now() - server.startedAt))],
          server.state === 'starting' && !features && ' · the first start takes a few minutes')),
      h('div.row', powerButtons())),
    waiting > 0 && features && server.state === 'stopped' && h('p.hint', `${waiting} ${waiting === 1 ? 'change is' : 'changes are'} waiting for the next start.`),
    h('div.columns',
      h('div.panel', h('h2', `Players ${on ? `${server.players.length} of ${settings['max-players'] || '?'}` : ''}`),
        server.players.length ? h('ul.plain', server.players.map((player) => h('li', h('strong', player.name), h('span.help', duration(Date.now() - player.since)))))
          : h('p.help', on ? 'Nobody is on right now.' : 'The server is off.')),
      h('div.panel', h('h2', 'Join on this computer'), h('p.help', 'Minecraft, Multiplayer, Add Server:'),
        copyable(addresses.port === 25565 ? 'localhost' : `localhost:${addresses.port}`))),
    h('div.panel', h('h2', 'Next steps'), h('ul.plain', todo.map(([text, page]) => h('li', h('button.link', { onclick: () => go(page) }, text))))));
}

/** The face from a skin: the head, with the hat layer on top. A letter until, or unless, there is one. */
function playerHead(name) {
  const heads = (app.heads ||= {});
  if (!(name in heads)) {
    heads[name] = null;
    call('head', name).then((url) => {
      if (!url) return;
      const image = new Image();
      image.onload = () => { heads[name] = image; render(); };
      image.src = url;
    }).catch(() => {});
  }
  if (!heads[name]) return h('span.head-icon', { 'aria-hidden': 'true' }, name.replace(/^\./, '')[0].toUpperCase());
  const canvas = h('canvas.head-icon', { width: 8, height: 8, 'aria-hidden': 'true' });
  const paint = canvas.getContext('2d');
  paint.drawImage(heads[name], 8, 8, 8, 8, 0, 0, 8, 8);
  paint.drawImage(heads[name], 40, 8, 8, 8, 0, 0, 8, 8);
  return canvas;
}

function playersPage() {
  const { server, whitelist, operators, banned, everyone, settings } = app.state;
  const closed = settings['white-list'] === 'true';
  const has = (list, name) => list.some((one) => one.toLowerCase() === name.toLowerCase());
  const run = async (event, action, name) => {
    const answer = await act(event, () => call('player', action, name));
    if (answer && server.state !== 'running') notice('ok', answer);
    if (!answer) render(); // puts a switch back that could not be changed
    return answer;
  };
  const button = (action, name, text, question) => h('button.small', {
    onclick: async (event) => {
      const target = event.currentTarget;
      if (question && !(await confirmFirst({ title: question, text: action === 'ban' ? 'They can not join again until you unban them.' : 'Operators can use every command, also those that stop the server.', yes: text, danger: action === 'ban' }))) return;
      run({ currentTarget: target }, action, name);
    },
  }, text);
  const online = new Set(server.players.map((player) => player.name.toLowerCase()));
  const row = (name) => {
    const operator = has(operators, name);
    const out = has(banned, name);
    const on = online.has(name.toLowerCase());
    // Operators get in without being on the list, and banned players never do.
    const may = !out && (operator || has(whitelist, name));
    return h('li',
      h('div.who', playerHead(name), h('div', h('strong', name),
        h('p.help', [on && 'playing now', operator && 'operator', out && 'banned'].filter(Boolean).join(' · ') || 'not playing'))),
      h('div.row',
        h('label.may', h('span.help', 'May join'), toggle({
          id: `may-${name}`, checked: may, disabled: operator || out, label: `${name} may join`,
          onchange: (event) => run(null, event.target.checked ? 'allow' : 'disallow', name),
        })),
        operator ? button('deop', name, 'Remove operator') : !out && button('op', name, 'Make operator', `Make ${name} an operator?`),
        on && button('kick', name, 'Kick'),
        out ? button('pardon', name, 'Unban') : button('ban', name, 'Ban', `Ban ${name}?`)));
  };
  const add = (event) => {
    event.preventDefault();
    const input = $('friend');
    act(null, async () => {
      const answer = await call('player', 'allow', input.value.trim());
      app.values.friend = '';
      $('friend').value = '';
      notice('ok', server.state === 'running' ? 'Added.' : answer);
    });
  };
  const ordered = [...everyone].sort((a, b) => online.has(b.toLowerCase()) - online.has(a.toLowerCase()));
  return h('section', head('Players'),
    h('div.panel', h('div.line', h('div', h('h2', 'Only people I allow can join'), h('p.help', closed ? 'Operators can always join.' : 'Off: anyone who knows the address can join, whatever the switches below say.')),
      toggle({ id: 'whitelist-on', checked: closed, label: 'Only allowed people can join',
        onchange: (event) => act(null, () => call('saveSettings', { 'white-list': event.target.checked })) })),
    h('form.row', { onsubmit: add }, h('input', { id: 'friend', placeholder: "A friend's Minecraft name", maxLength: 17, value: app.values.friend || '', oninput: (e) => { app.values.friend = e.target.value; } }), h('button', 'Add'))),
    h('div.panel', ordered.length ? h('ul.people', ordered.map(row)) : h('p.help', 'Nobody yet. Add your friends by their Minecraft name.')));
}

function worldPage() {
  const { server, rules, settings } = app.state;
  if (server.state !== 'running') {
    return h('section', head('World'), h('div.panel', h('p', server.state === 'stopped' ? 'Start the server to change the time, the weather and the rules.' : 'One moment…'),
      h('div.row', server.state === 'stopped' && powerButtons())));
  }
  const press = (action, text) => h('button', { id: `world-${action}`, onclick: (event) => act(event, () => call('world', action)) }, text);
  const rule = (id, title, text) => h('div.line', h('div', h('strong', title), h('p.help', text)),
    toggle({ id: `rule-${id}`, checked: rules[id], disabled: !(id in rules), label: title, onchange: (event) => act(null, () => call('setRule', id, event.target.checked)) }));
  return h('section', head('World'),
    h('div.panel', h('h2', 'Time of day'), h('div.row', press('morning', 'Morning'), press('noon', 'Noon'), press('evening', 'Evening'), press('night', 'Night'))),
    h('div.panel', h('h2', 'Weather'), h('div.row', press('clear', 'Clear'), press('rain', 'Rain'), press('thunder', 'Thunder'))),
    h('div.panel.form',
      rule('alwaysDay', 'Always day', 'The sun stays up.'),
      rule('sameWeather', 'Always clear weather', 'No rain or storms.'),
      rule('keepInventory', 'Keep items on death', 'Players keep what they carry when they die.'),
      rule('noGriefing', 'Mobs do not damage blocks', 'Creepers leave your house alone. Villagers then stop farming too.')),
    h('div.panel.line', h('div', h('strong', 'Difficulty'), h('p.help', 'Peaceful removes the monsters.')),
      select({ id: 'world-difficulty', value: settings.difficulty, options: ['peaceful', 'easy', 'normal', 'hard'], onchange: (e) => act(null, () => call('saveSettings', { difficulty: e.target.value })) })),
    h('p.small', 'These buttons change the main world. To give yourself more commands in the game, make yourself an operator on the Players page.'));
}

const isOn = (module) => {
  const waiting = app.state.waitingSettings[`${module.id}.enabled`];
  return waiting ? waiting === 'on' : !['off', 'not available right now'].includes(module.status);
};

function featuresPage() {
  const { features, server, styles, waitingProfile } = app.state;
  if (!features) {
    return h('section', head('Cubora features'), h('div.panel', h('p', server.state === 'stopped'
      ? 'Start the server once. Cubora then tells the launcher what it can do, and you can change it here.'
      : 'Cubora is being asked what it can do. This takes a moment after the start.'), h('div.row', server.state === 'stopped' && powerButtons())));
  }
  const search = (app.values.search || '').toLowerCase();
  const filter = app.values.filter || 'all';
  const shown = features.filter((module) => (filter === 'all' || (filter === 'on') === isOn(module))
    && (!search || `${module.name} ${module.id} ${module.description} ${module.settings.map((s) => s.description).join(' ')}`.toLowerCase().includes(search)));
  return h('section', head('Cubora features'),
    h('div.panel', field('Server style', h('div.row',
      select({ id: 'style', value: app.values.style || waitingProfile || '', onchange: (e) => { app.values.style = e.target.value; render(); }, options: [['', 'Choose…'], ...styles.map((s) => [s.id, s.name])] }),
      h('button', {
        disabled: !app.values.style,
        onclick: async (event) => {
          const style = styles.find((one) => one.id === app.values.style);
          if (!(await confirmFirst({ title: `Change to ${style.name}?`, text: `${style.text} This switches many features on or off at once. Data of features that go off is kept.`, yes: 'Change' }))) return;
          const answer = await act(event, () => call('changeStyle', style.id));
          if (!answer) return;
          app.values.style = '';
          notice('ok', style.after ? `${answer} Then finish it in the game: ${style.after}` : answer);
          render();
        },
      }, 'Apply')), 'Switches a whole set of features for one kind of server.')),
    h('div.row.tools', h('input', { id: 'search', type: 'search', placeholder: 'Search features', value: app.values.search || '', oninput: (e) => { app.values.search = e.target.value; render(); } }),
      select({ id: 'filter', value: filter, options: [['all', 'All'], ['on', 'On'], ['off', 'Off']], onchange: (e) => { app.values.filter = e.target.value; render(); } }),
      h('span.help', `${shown.length} of ${features.length}`)),
    h('div.modules', shown.map(moduleRow)),
    !shown.length && h('p.help', 'Nothing matches.'));
}

async function changeFeature(key, value) {
  const answer = await act(null, () => call('setFeature', key, value));
  if (answer) notice(answer.ok ? 'ok' : 'warn', answer.text);
  render(); // also puts a switch back that Cubora refused
}

function moduleRow(module) {
  const open = app.values.open === module.id;
  const broken = module.status === 'failed to start' || module.status === 'waiting to start';
  const discord = module.status === 'not available right now';
  return h('article.module',
    h('div.line',
      h('button.expand', { id: `open-${module.id}`, 'aria-expanded': String(open), onclick: () => { app.values.open = open ? null : module.id; render(); } },
        h('strong', module.name), broken && h('span.tag.warn', module.status), discord && h('span.tag', 'needs the Discord bot'), h('span.help', module.description)),
      toggle({ id: `switch-${module.id}`, checked: isOn(module), label: module.name, disabled: discord, onchange: (e) => changeFeature(`${module.id}.enabled`, e.target.checked) })),
    open && h('div.settings',
      module.notes.map((note) => h('p.help', h('b', `${note.label}: `), note.text)),
      module.settings.map(settingRow),
      !module.settings.length && h('p.help', 'There is nothing else to set here.')));
}

function settingRow(setting) {
  const waiting = app.state.waitingSettings[setting.key];
  const value = waiting ?? setting.value;
  const id = `set-${setting.key}`;
  const change = (e) => changeFeature(setting.key, e.target.type === 'checkbox' ? e.target.checked : e.target.value);
  const control = setting.type === 'switch' ? toggle({ id, checked: value === 'on', label: setting.description, onchange: change })
    : h('input', { id, type: setting.type === 'number' ? 'number' : 'text', min: setting.min, max: setting.type === 'number' ? setting.max : undefined,
      maxLength: setting.type === 'text' ? setting.max : undefined, value, onchange: change });
  return h('label.line.setting', h('span', setting.description, h('span.help', ` ${setting.key}`), waiting !== undefined && h('span.tag', 'at the next start')), control);
}

function consolePage() {
  const log = h('div.log', { id: 'log', tabIndex: 0, role: 'log', 'aria-label': 'Server console' });
  for (const line of app.lines) log.append(logLine(line));
  const enter = (event) => {
    event.preventDefault();
    const line = $('command').value.trim();
    if (!line) return;
    act(null, async () => {
      await call('command', line.replace(/^\//, ''));
      app.history.push(line);
      app.historyAt = app.history.length;
      app.values.command = '';
      $('command').value = '';
    });
  };
  const keys = (event) => {
    if (!['ArrowUp', 'ArrowDown'].includes(event.key) || !app.history.length) return;
    event.preventDefault();
    app.historyAt = Math.max(0, Math.min(app.history.length, app.historyAt + (event.key === 'ArrowUp' ? -1 : 1)));
    event.target.value = app.values.command = app.history[app.historyAt] || '';
  };
  return h('section.console', head('Console', powerButtons()), log,
    h('form.row', { onsubmit: enter },
      h('input', { id: 'command', placeholder: app.state.server.state === 'running' ? 'Type a command, for example: say Hello' : 'Start the server to type commands', autocomplete: 'off',
        disabled: app.state.server.state !== 'running', value: app.values.command || '', oninput: (e) => { app.values.command = e.target.value; }, onkeydown: keys }),
      h('button', 'Send')));
}

function logLine(line) {
  const kind = /^\[[\d:]+ (WARN|ERROR|FATAL)/.exec(line)?.[1] || (/^\s+at |^Caused by|^\S+(Exception|Error)\b/.test(line) ? 'ERROR' : '');
  return h('div', { className: kind === 'WARN' ? 'warn' : kind ? 'error' : '' }, line);
}

function discordPage() {
  const { bot, server } = app.state;
  if (!bot) {
    return h('section', head('Discord bot'),
      h('div.panel', h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. It is online while the server is on.'),
        botSteps(app.values.token || '', (token) => { app.values.token = token; }),
        h('div.row', h('button.primary', {
          onclick: (event) => act(event, async () => {
            const result = await call('connectBot', app.values.token);
            app.values.token = '';
            app.values.missing = result.missing;
            notice('ok', `Connected to ${result.bot.name}.${result.restart ? ' Restart the server to bring it online.' : ''}`);
            render();
          }),
        }, 'Connect'))));
  }
  const missing = app.values.missing || [];
  return h('section', head('Discord bot'),
    missing.length > 0 && h('div.panel.warn', h('h2', 'One thing is missing'), h('p', `Switch on ${missing.join(' and ')} on the `, link('botPage', 'Bot page'), ' and save. The bot can not start without it.')),
    h('div.panel', h('h2', bot.name), h('p.help', server.state === 'running' ? 'The bot runs inside your server.' : 'The bot comes online when you start the server.'),
      h('ol.steps',
        h('li', h('button.primary', { onclick: (event) => act(event, () => call('open', 'invite')) }, 'Invite the bot to your Discord'), h('span.help', 'You need the right to manage that Discord server.')),
        h('li', 'Start the server, then type ', h('code', '/setup'), ' in your Discord. The bot makes the channels and roles it needs.'),
        h('li', 'Type ', h('code', '/bridge'), ' to choose the channel that shares its chat with Minecraft.')),
      h('div.row',
        h('button', {
          onclick: (event) => act(event, async () => {
            const result = await call('checkBot');
            app.values.missing = result.missing;
            if (!result.missing.length) notice('ok', 'Discord accepts the bot, and everything it needs is switched on.');
            render();
          }),
        }, 'Check the bot'),
        h('button', {
          onclick: async (event) => {
            if (await confirmFirst({ title: 'Disconnect the bot?', text: 'The launcher forgets the token. The bot stays in your Discord, but offline.', yes: 'Disconnect', danger: true })) act(event, () => call('forgetBot'));
          },
        }, 'Disconnect'))));
}

function joinPage() {
  const { addresses, settings, paper } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  return h('section', head('How friends join'),
    settings['white-list'] === 'true' && h('p.hint', 'Only allowed people can join. ', h('button.link', { onclick: () => go('players') }, 'Add your friends')),
    h('div.panel', h('h2', 'In your home, on the same Wi-Fi'),
      h('p', `They open Minecraft ${paper.version}, Multiplayer, Add Server, and enter:`),
      addresses.lan.length ? h('div.row', addresses.lan.map((address) => copyable(address + port))) : h('p.help', 'This computer is not connected to a network.'),
      h('p.help', 'If it does not work, allow Java in the firewall of this computer. Windows asks about this at the first start.')),
    h('div.panel', h('h2', 'Over the internet, the easy way'),
      h('p', 'playit.gg gives your server a public address without touching your router. It is a separate service that others run, with a free plan. Your friends connect through it, and it hides your home address.'),
      h('ol.steps',
        h('li', 'Download the ', link('playitPlugin', 'playit plugin'), ' and put it in the ', h('button.link', { onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'plugins folder'), '.'),
        h('li', 'Restart the server and open the ', h('button.link', { onclick: () => go('console') }, 'Console'), '. It shows a link that starts with playit.gg. Open it and sign in.'),
        h('li', 'playit shows an address. Give that one to your friends.'))),
    h('div.panel', h('h2', 'Over the internet, with your router'),
      h('p', 'In the settings of your router, forward TCP port ', copyable(String(addresses.port)), ' to this computer', addresses.lan[0] ? [' (', h('code', addresses.lan[0]), ')'] : '', '. Your friends then enter your public address, which the router shows too.'),
      h('p.help', 'Everyone who joins learns your public address, so only do this with people you trust. Some internet providers do not allow it.')));
}

function backupsPage() {
  const { backups, server, dailyBackup, busy } = app.state;
  const kinds = { manual: 'Made by you', automatic: 'Automatic', 'before update': 'Before an update' };
  return h('section', head('Backups', h('button.primary', {
    id: 'backup', disabled: Boolean(busy), onclick: (event) => act(event, async () => { await call('backup'); notice('ok', 'The backup is done.'); }),
  }, 'Back up now')),
  h('div.panel.line', h('div', h('strong', 'Back up once a day'), h('p.help', 'When the server starts and the last one is older than a day. The newest five are kept.')),
    toggle({ id: 'daily', checked: dailyBackup, label: 'Back up once a day', onchange: (e) => act(null, () => call('saveSettings', { dailyBackup: e.target.checked })) })),
  h('div.panel', backups.length ? h('ul.people', backups.map((one) => h('li',
    h('div', h('strong', when(one.created)), h('span.help', ` ${kinds[one.kind] || ''} · Minecraft ${one.paper} · ${size(one.size)}`)),
    h('div.row',
      h('button.small', {
        disabled: server.state !== 'stopped' || Boolean(busy), title: server.state === 'stopped' ? '' : 'Stop the server first',
        onclick: async (event) => {
          if (!(await confirmFirst({ title: 'Go back to this backup?', text: `Worlds, players and settings become what they were on ${when(one.created)}. What you have now is kept in a folder beside the server.`, yes: 'Restore' }))) return;
          const aside = await act(event, () => call('restoreBackup', one.id));
          if (aside) notice('ok', `Restored. What was there before is in ${aside}`);
        },
      }, 'Restore'),
      h('button.small', {
        onclick: async (event) => {
          if (await confirmFirst({ title: 'Delete this backup?', text: when(one.created), yes: 'Delete', danger: true })) act(event, () => call('deleteBackup', one.id));
        },
      }, 'Delete'))))) : h('p.help', 'There is no backup yet.')),
  h('p.small', h('button.link', { onclick: (event) => act(event, () => call('openFolder', 'backups')) }, 'Open the backup folder'), '. Copy important backups to another drive too.'));
}

const LABELS = {
  motd: ['Name of the server', 'Shown in the server list.'],
  'max-players': ['Most players at once'],
  difficulty: ['Difficulty'],
  gamemode: ['Game mode for new players'],
  'view-distance': ['View distance', 'How many chunks players see. Lower it when the server is slow.'],
  'simulation-distance': ['Simulation distance', 'How many chunks around players are alive. Lower it when the server is slow.'],
  'server-port': ['Port', 'Leave it at 25565 unless another server uses it.'],
};

function settingsPage() {
  const { settings, limits, memory, restartAfterCrash, server, root } = app.state;
  const edits = (app.values.edits ||= {});
  const control = (key) => {
    const rule = limits[key];
    const value = edits[key] ?? settings[key];
    const change = (e) => { edits[key] = e.target.value; $('save').disabled = false; };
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
  h('div.panel.form', Object.keys(LABELS).filter((key) => key in settings).map((key) => field(LABELS[key][0], control(key), LABELS[key][1])),
    memoryField(edits.memoryMb ?? memory.value, (value) => { edits.memoryMb = value; $('save').disabled = false; })),
  h('div.panel.line', h('div', h('strong', 'Start again after a crash'), h('p.help', 'At most twice in 15 minutes.')),
    toggle({ id: 'crash', checked: restartAfterCrash, label: 'Start again after a crash', onchange: (e) => act(null, () => call('saveSettings', { restartAfterCrash: e.target.checked })) })),
  h('div.panel', h('h2', 'Files'), h('p.help', root), h('p.help', 'Other plugins go in the plugins folder. Restart the server after adding one.'),
    h('div.row', h('button', { onclick: (event) => act(event, () => call('openFolder', 'server')) }, 'Open server folder'),
      h('button', { onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'Open plugins folder'))));
}

function updatesPage() {
  const { updates, paper, plugin, version, server, busy } = app.state;
  const off = server.state === 'stopped' && !busy;
  const update = (text, question, action, ...args) => h('button.primary', {
    disabled: !off, title: off ? '' : 'Stop the server first',
    onclick: async (event) => {
      if (question && !(await confirmFirst(question))) return;
      if ((await act(event, async () => { await call(action, ...args); return true; }))) notice('ok', 'Updated. A backup from before is on the Backups page.');
    },
  }, text);
  const newer = updates?.minecraft.filter((one) => !updates.early.includes(one)) || [];
  const chosen = newer.includes(app.values.upgrade) ? app.values.upgrade : newer[0];
  return h('section', head('Updates', h('button', { id: 'check', disabled: Boolean(busy), onclick: (event) => act(event, () => call('checkUpdates')) }, 'Check now')),
    !off && h('p.hint', 'Stop the server to install updates.'),
    h('div.panel.line', h('div', h('h2', 'Cubora'), h('p.help', `Installed: ${plugin.version}`)),
      updates && (updates.plugin ? update(`Update to ${updates.plugin}`, null, 'updatePlugin') : h('span.good', 'Up to date'))),
    h('div.panel.line', h('div', h('h2', `Paper for Minecraft ${paper.version}`), h('p.help', `Installed: build ${paper.build}`)),
      updates && (updates.build ? update(`Update to build ${updates.build}`, null, 'updatePaper', paper.version) : h('span.good', 'Up to date'))),
    newer.length > 0 && h('div.panel.line', h('div', h('h2', 'Newer Minecraft version'), h('p.help', 'Everyone needs the new version to join, and other plugins must support it. The world can not go back, except from a backup.')),
      h('div.row', select({ id: 'upgrade', value: chosen, options: newer, onchange: (e) => { app.values.upgrade = e.target.value; render(); } }),
        update('Upgrade', { title: `Upgrade to Minecraft ${chosen}?`, text: 'A backup is made first. After the upgrade everyone needs the new version to join.', yes: 'Upgrade' }, 'updatePaper', chosen))),
    h('div.panel.line', h('div', h('h2', 'This launcher'), h('p.help', `Installed: ${version}`)),
      updates?.launcher && h('button', { onclick: (event) => act(event, () => call('open', 'releases')) }, `Download ${updates.launcher.version}`)),
    updates && h('p.small', `Last checked ${when(updates.checkedAt)}.`));
}

function hostingPage() {
  return h('section', head('Cubora at a hosting provider'),
    h('p.lead', 'This works at every provider that lets you use Paper and upload your own plugins.'),
    h('div.panel', h('ol.steps',
      h('li', h('button.primary', { id: 'save-plugin', onclick: (event) => act(event, async () => { const file = await call('savePlugin'); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save the plugin file')),
      h('li', 'In the panel of your provider choose ', h('b', 'Paper'), ' as the server software, version 1.20.1 or newer.'),
      h('li', 'Open the file manager, go into the ', h('b', 'plugins'), ' folder and upload ', h('code', 'minecord.jar'), '.'),
      h('li', 'Restart the server. Join it and type ', h('code', '/setup'), ' to choose your features. You must be an operator: type ', h('code', 'op YourName'), ' in the console of the panel.'),
      h('li', 'For the Discord bot, open ', h('code', 'plugins/Minecord/config.yml'), ' in the file manager, put your bot token after ', h('code', 'token:'), ' and restart. You make a bot in the ', link('discordApps', 'Discord Developer Portal'), '. On its Bot page switch on Server Members Intent and Message Content Intent.'))),
    h('div.panel', h('h2', 'No server yet?'),
      h('p.help', 'These let you upload your own plugin, according to their own pages in December 2026. We have not tried them, and their offers change. On a free plan the bot is only online while your server is, and a server with little memory may be too small.'),
      [[true, 'Free'], [false, 'Paid']].map(([free, title]) => [h('h2', title),
        h('ul.plain', app.state.hosts.filter((host) => host.free === free).map((host) => h('li', link(`host-${host.id}`, host.name), h('span.help', host.note))))])),
    !app.state.installed && h('div.row', h('button', { onclick: () => go('welcome') }, 'Back')));
}
