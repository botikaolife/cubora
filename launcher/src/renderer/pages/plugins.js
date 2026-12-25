'use strict';

/* The plugins of this server: what is installed, adding your own, and finding more on Modrinth. */

async function readPlugins() {
  const id = app.state.open;
  const found = await act(null, () => call('plugins'));
  if (!found || app.state.open !== id) return;
  app.values.plugins = found;
  if (app.page === 'plugins') render();
}

async function addPlugins(files) {
  if (!files.length) return;
  const added = await act(null, () => call('addPlugins', files));
  if (added?.length) notice('ok', `Added ${added.join(', ')}.${app.state.server.state === 'running' ? ' Restart the server to load it.' : ''}`);
  await readPlugins();
}

const trusted = () => confirmFirst({
  title: 'Add this plugin?',
  text: 'A plugin can do anything the server can, also with files on this computer. Only add plugins you trust.',
  yes: 'Add it',
});

async function searchPlugins(event) {
  const text = (app.values.query || '').trim();
  const found = await act(event, () => call('searchPlugins', text));
  if (!found) return;
  app.values.found = found;
  render();
}

/** Where a plugin file can be dropped or chosen; also on the Developer page. */
function pluginDrop() {
  const add = async (files) => {
    if (files?.length && await trusted()) addPlugins(files);
  };
  return h('div.panel.drop', {
    ondragover: (e) => { e.preventDefault(); e.currentTarget.classList.add('over'); },
    ondragleave: (e) => e.currentTarget.classList.remove('over'),
    ondrop: (e) => {
      e.preventDefault();
      e.currentTarget.classList.remove('over');
      add([...e.dataTransfer.files].map((file) => window.cubora.pathOf(file)).filter(Boolean));
    },
  }, h('h2', 'Add your own plugin'), h('p.help', 'Drag a .jar file into this box, or choose it.'),
    h('div.row', h('button.primary.big', { id: 'plugin-add', disabled: Boolean(app.state.busy), onclick: async (event) => add(await act(event, () => call('choosePlugins'))) }, 'Choose a plugin file')));
}

function pluginsPage() {
  const { server, busy } = app.state;
  const off = server.state === 'stopped' && !busy;
  const list = app.values.plugins;
  const voice = list?.some((one) => one.on && /^voicechat$/i.test(one.name));
  const change = async (event, ...args) => {
    await act(event, () => call(...args));
    await readPlugins();
  };
  const row = (one) => h('li',
    h('div', h('strong', one.name), one.version && h('span.help', ` ${one.version}`), !one.on && h('span.tag', 'off'),
      one.problems.map((problem) => h('span.problem.block', problem))),
    one.cubora ? h('span.help', 'Part of Cubora') : h('div.row',
      h('button.small', { id: `remove-${one.file}`, disabled: !off, title: off ? '' : 'Stop the server first', onclick: async (event) => {
        const target = event.currentTarget;
        if (await confirmFirst({ title: `Remove ${one.name}?`, text: 'Its file is deleted. Its settings and data stay in the plugins folder.', yes: 'Remove', danger: true })) change({ currentTarget: target }, 'removePlugin', one.file);
      } }, 'Remove'),
      toggle({ id: `plugin-${one.file}`, checked: one.on, label: one.name, disabled: !off, onchange: (e) => change(null, 'togglePlugin', one.file, e.target.checked) })));
  return h('section', head('Plugins', !app.phone && h('button', { id: 'plugins-folder', onclick: (event) => act(event, () => call('openFolder', 'plugins')) }, 'Open folder')),
  server.state !== 'stopped' && h('p.hint', 'New plugins are loaded after a restart. Stop the server to remove or switch off one.'),
  !app.phone && h('p', 'Your server can run any Paper, Spigot or Bukkit plugin next to Cubora. Add your own file, or find one below.'),
  !app.phone && pluginDrop(),
  h('div.panel', h('h2', 'Find more on Modrinth'),
    h('p.help', 'A free library. Only plugins that list your Minecraft version are shown. What you type is sent to modrinth.com. ', link('modrinth', 'Open the website')),
    h('form.row', { onsubmit: (e) => { e.preventDefault(); searchPlugins(null); } },
      h('input', { id: 'query', type: 'search', placeholder: 'For example: voice chat', value: app.values.query || '', oninput: (e) => { app.values.query = e.target.value; } }),
      h('button', { id: 'query-go', type: 'submit' }, 'Search')),
    app.values.found && h('ul.people', app.values.found.map((one) => h('li',
      h('div', h('strong', one.name), h('span.help.block', `${one.text} · ${one.downloads.toLocaleString('en-GB')} downloads`)),
      h('button.small', { id: `get-${one.id}`, disabled: Boolean(busy), onclick: async (event) => {
        const target = event.currentTarget;
        if (!(await trusted())) return;
        const added = await act({ currentTarget: target }, () => call('installPlugin', one.id));
        if (added?.length) notice('ok', `Added ${added.join(', ')}.${app.state.server.state === 'running' ? ' Restart the server to load it.' : ''}`);
        readPlugins();
      } }, 'Add')))),
    !app.values.found && h('div.row', h('button', { id: 'query-popular', onclick: (event) => { app.values.query = ''; searchPlugins(event); } }, 'Show popular plugins')),
    app.values.found && !app.values.found.length && h('p.help', 'Nothing found for your Minecraft version.')),
  voice && h('p.hint', 'Simple Voice Chat: everyone who wants to talk also needs its mod in their own Minecraft, and UDP port 24454 has to reach this computer.'),
  h('div.panel', h('h2', 'On your server'), !list ? h('p.help', 'Reading the plugins folder…') : h('ul.people', list.map(row))));
}
