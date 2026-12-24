'use strict';

/* What new players get when they first join, and a few things staff need now and then. */

const readKit = () => app.state.server.state === 'running' && act(null, () => call('readKit'));

const itemName = (id) => id.replace(/_/g, ' ');

function kitPage() {
  const { kit, server, features } = app.state;
  const off = features?.find((module) => module.id === 'kits')?.status === 'off';
  const change = async (event, ...args) => {
    const answer = await act(event, () => call('changeKit', ...args));
    if (answer) notice('ok', answer);
    render(); // also puts a switch back that was refused
  };
  const run = (line) => async (event) => {
    await act(event, () => call('command', line));
    go('console');
  };
  let body;
  if (server.state !== 'running') {
    body = h('div.panel', h('p', server.state === 'stopped' ? 'Start the server to change the starter kit.' : 'One moment…'), h('div.row', server.state === 'stopped' && powerButtons()));
  } else if (off) {
    body = h('div.panel', h('p', 'Starter kits are switched off.'), h('div.row', h('button.primary', {
      id: 'kit-on', onclick: async (event) => { await act(event, () => call('setFeature', 'kits.enabled', true)); await readKit(); },
    }, 'Switch them on')));
  } else if (!kit) {
    body = h('div.panel', h('p', 'The kit could not be read. The console may say why.'), h('div.row', h('button', { id: 'kit-again', onclick: readKit }, 'Try again')));
  } else {
    const players = server.players.map((player) => player.name);
    const from = players.includes(app.values.kitFrom) ? app.values.kitFrom : players[0];
    body = [
      h('div.panel.lines', h('h2', 'In the kit'),
        h('div.line', h('div', h('strong', 'Give it to new players'), h('p.help', 'Once, when they join for the first time.')),
          toggle({ id: 'kit-join', checked: kit.firstJoin, label: 'Give it to new players', onchange: (e) => change(null, 'join', e.target.checked) })),
        kit.items.map((one, i) => h('div.line', h('div', h('strong', `${one.amount} × ${itemName(one.item)}`), one.special && h('span.help', ' with its name or enchantments')),
          h('button.small', { id: `kit-remove-${i}`, title: 'Takes every stack of this item out of the kit', onclick: (event) => change(event, 'remove', one.item) }, 'Remove'))),
        !kit.items.length && h('p.help', 'Nothing yet.'),
        h('div.row',
          h('input', { id: 'kit-item', placeholder: 'Item, such as stone sword', 'aria-label': 'Item', value: app.values.kitItem || '', oninput: (e) => { app.values.kitItem = e.target.value; } }),
          h('input', { id: 'kit-amount', type: 'number', min: 1, max: 64, 'aria-label': 'Amount', value: app.values.kitAmount ?? 1, oninput: (e) => { app.values.kitAmount = e.target.value; } }),
          h('button', { id: 'kit-add', onclick: (event) => change(event, 'add', $('kit-item').value, $('kit-amount').value) }, 'Add'))),
      h('div.panel', h('h2', 'Copy from a player'),
        h('p.help', 'Join the server, carry exactly what new players should get, then copy it. This replaces the kit and keeps enchantments and names.'),
        players.length ? h('div.row',
          select({ id: 'kit-from', value: from, options: players, onchange: (e) => { app.values.kitFrom = e.target.value; } }),
          h('button.primary', { id: 'kit-copy', onclick: async (event) => {
            const button = { currentTarget: event.currentTarget };
            const name = $('kit-from').value;
            if (await confirmFirst({ title: `Replace the kit with what ${name} carries?`, text: 'What is in the kit now is taken out.', yes: 'Replace' })) change(button, 'copy', name);
          } }, 'Use their items'))
          : h('p.small', 'Nobody is on the server right now.')),
    ];
  }
  return h('section', head('Starter kit', h('button', { id: 'kit-back', onclick: () => go('features') }, 'Back to Features')), body,
    server.state === 'running' && h('div.panel', h('h2', 'Looking after the server'),
      h('p.help', 'Things you need now and then. The answer shows in the console.'),
      h('div.row',
        h('button', { id: 'tool-check', onclick: run('cubora check') }, 'Check for problems'),
        h('button', { id: 'tool-report', onclick: run('cubora report') }, 'Write a support report'),
        h('button', { id: 'tool-reload', onclick: run('cubora reload') }, 'Read the settings files again'))));
}
