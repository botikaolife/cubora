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

function developerPage() {
  const info = app.values.developer;
  const problems = problemLines();
  const folder = (which, text) => h('button', { id: `open-${which}`, onclick: (event) => act(event, () => call('openFolder', which)) }, text);
  return h('section', head('Developer', h('button', { id: 'developer-refresh', onclick: readDeveloper }, 'Refresh')),
    h('div.panel', h('h2', 'This server'),
      info ? h('div.facts', Object.entries(info).flatMap(([name, value]) => [h('span.help', name), h('code', value)])) : h('p.help', 'Reading…')),
    h('div.panel', h('h2', 'Warnings and errors'),
      problems.length ? h('div.log', { tabIndex: 0 }, problems.map(logLine)) : h('p.help', 'None since the server was last started.'),
      h('p.help', 'The full log is on the Console page and in the logs folder. Before you share a log, look for names and addresses in it.')),
    h('div.panel', h('h2', 'Files'),
      h('div.row', folder('logs', 'Logs'), folder('cubora', 'Cubora settings (config.yml)'), folder('plugins', 'Plugins'), folder('server', 'Server folder')),
      h('p.help', 'Change files while the server is off, or restart it afterwards. What is installed is on the ', h('button.link', { onclick: () => go('plugins') }, 'Plugins page'), '.')),
    h('div.panel', h('h2', 'Build on Cubora'), h('ul.plain',
      h('li', link('apiDocs', 'Plugin API: ask Cubora something from your own plugin')),
      h('li', link('codeMap', 'Where everything is in the code')),
      h('li', link('contributing', 'How to contribute')),
      h('li', link('firstTasks', 'Small first tasks')),
      h('li', link('problems', 'Report a problem')))));
}
