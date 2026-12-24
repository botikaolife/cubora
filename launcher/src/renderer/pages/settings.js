'use strict';

/* Settings of the whole server that Minecraft or the launcher keeps. */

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
  const { id, name, settings, limits, memoryMb, restartAfterCrash, server, root, worlds, busy } = app.state;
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
  worlds && h('p.hint', 'These settings count for the whole server. Each world has its own on the ', h('button.link', { onclick: () => go('worlds') }, 'Worlds page'), '.'),
  h('div.panel.form', Object.keys(LABELS).filter((key) => key in settings && !(worlds && key === 'difficulty')).map((key) => field(LABELS[key][0], control(key), LABELS[key][1])),
    memoryField(edits.memoryMb ?? memoryMb, (value) => { edits.memoryMb = value; $('save').disabled = false; })),
  h('div.panel.line', h('div', h('strong', 'Start again after a crash'), h('p.help', 'At most twice in 15 minutes.')),
    toggle({ id: 'crash', checked: restartAfterCrash, label: 'Start again after a crash', onchange: (e) => act(null, () => call('saveSettings', { restartAfterCrash: e.target.checked })) })),
  h('div.panel', h('h2', 'Files'), h('p.help', root), h('p.help', 'Other plugins go in the plugins folder. Restart the server after adding one.'),
    h('div.row', h('button', { onclick: (event) => act(event, () => call('openFolder', 'server')) }, 'Open server folder'),
      h('button', { onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'Open plugins folder'))),
  h('div.panel.line', h('div', h('strong', 'Take this server off the list'), h('p.help', 'Its folder with the worlds and backups stays on your computer.')),
    h('button', {
      id: 'forget', disabled: server.state !== 'stopped' || Boolean(busy), title: server.state === 'stopped' ? '' : 'Stop the server first',
      onclick: async (event) => {
        if (!(await confirmFirst({ title: `Take ${name} off the list?`, text: `Nothing is deleted. To use it again later, bring it in from ${root}. A connected Discord bot has to be connected again.`, yes: 'Take off the list', danger: true }))) return;
        if (await act(event, async () => { await call('forget', id); return true; })) go(startPage());
      },
    }, 'Take off')));
}
