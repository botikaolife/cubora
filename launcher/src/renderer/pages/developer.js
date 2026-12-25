'use strict';

/* Developer mode: the numbers, problems, files and documents behind the friendly pages. */

const readDeveloper = () => act(null, async () => {
  const id = app.state.open;
  const info = await call('developerInfo');
  if (app.state.open !== id || app.page !== 'developer') return;
  app.values.developer = info;
  render();
});

/** The warnings and errors in what the console has said, newest last. */
function problemLines() {
  return app.lines.filter((line) => ['warn', 'error'].includes(logLine(line).className)).slice(-60);
}

const VERSIONS = ['Minecraft', 'Paper build', 'Java', 'Cubora plugin', 'Launcher'];

const facts = (entries) => h('div.facts', entries.flatMap(([name, value]) => [h('span.help', name), h('code', value)]));

async function copyReport(event) {
  if (await act(event, async () => { await call('copyReport'); return true; })) notice('ok', 'Copied. Paste it where you ask for help.');
}

function developerPage() {
  const info = app.values.developer;
  const { server } = app.state;
  const problems = problemLines();
  const folder = (which, text) => h('button', { id: `open-${which}`, onclick: (event) => act(event, () => call('openFolder', which)) }, text);
  const all = Object.entries(info || {});
  return h('section', head('Developer', h('button', { id: 'developer-refresh', onclick: readDeveloper }, 'Refresh')),
    h('div.panel.line', h('div', h('strong', 'The server'), h('p.state', { className: `state ${stateClass(server)}` }, h('i.dot'), stateName(server))),
      h('div.row', powerButtons())),
    h('div.panel', h('h2', 'Versions'), info ? facts(all.filter(([name]) => VERSIONS.includes(name))) : h('p.help', 'Reading…')),
    h('div.panel', h('h2', 'Need help with a problem?'),
      h('p.help', 'This copies versions, plugins and the last lines of the console. IP addresses, addresses of your server, passwords, tokens and chat are removed. Player names stay, so read it before you post it.'),
      h('div.row', h('button.primary', { id: 'copy-report', onclick: copyReport }, 'Copy a problem report'), link('problems', 'Report a problem on GitHub'), link('community', 'Ask on our Discord'))),
    h('div.panel', h('h2', 'Folders'),
      h('div.row', folder('server', 'Server folder'), folder('plugins', 'Plugins folder'), folder('logs', 'Logs'), folder('cubora', 'Cubora settings (config.yml)')),
      h('p.help', 'Change files while the server is off, or restart it afterwards. What is installed is on the ', h('button.link', { onclick: () => go('plugins') }, 'Plugins page'), '.')),
    pluginDrop(),
    h('div.panel', h('h2', 'Warnings and errors'),
      problems.length ? h('div.log', { tabIndex: 0 }, problems.map(logLine)) : h('p.help', 'None since the server was last started.')),
    h('div.panel', h('details.fold', { open: Boolean(app.values.developerDetails), ontoggle: (event) => { app.values.developerDetails = event.currentTarget.open; } },
      h('summary', 'More about this server'), facts(all.filter(([name]) => !VERSIONS.includes(name))))),
    h('div.panel', h('h2', 'Build on Cubora'), h('ul.plain',
      h('li', link('addons', 'Make your own addon, step by step')),
      h('li', link('addonExample', 'An example addon to copy')),
      h('li', link('apiDocs', 'Plugin API: ask Cubora something from your own plugin')),
      h('li', link('codeMap', 'Where everything is in the code')),
      h('li', link('contributing', 'How to contribute')),
      h('li', link('firstTasks', 'Small first tasks')))));
}
