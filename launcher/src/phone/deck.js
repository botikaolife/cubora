'use strict';

/* The first tab: how the server is, its power, and actions, also of your own. */

const running = () => app.state.server.state === 'running';

/** Runs something and says what the server answered. */
async function press(event, ...request) {
  const answer = await act(event, () => call(...request));
  if (answer === undefined) return;
  buzz(20);
  if (typeof answer === 'string') notice('ok', answer);
}

/** What the owner of the server lets this phone do. The launcher checks it again. */
const helper = () => app.state.phone.role === 'helper';

/** A button of the grid. */
function tile({ id, picture, name, note, colour = 'grey', disabled, onclick }) {
  return h('button.tile', { id, className: `tile ${colour}`, disabled, onclick }, icon(picture), h('span.name', name), note && h('span.help', note));
}

const tiles = (...all) => h('div.deck', all);

function deckTab() {
  const { server, deck, busy } = app.state;
  const editing = !helper() && app.values.editing;
  const mine = (one) => tile({
    id: `deck-${one.id}`, picture: one.icon, name: raw(one.name), colour: one.colour,
    // Off, only a button that starts the server is of use.
    disabled: !editing && !running() && !(server.state === 'stopped' && one.onServer),
    onclick: (event) => (editing ? editButton(one) : press(event, 'pressButton', one.id)),
  });
  return h('section',
    statusCard(),
    h('div.head', h('h2', 'Actions'), !helper() && h('button.small', { id: 'edit-deck', 'aria-pressed': String(Boolean(editing)), onclick: () => { app.values.editing = !editing; render(); } }, icon(editing ? 'arrow-left' : 'pencil'), h('span', editing ? 'Done' : 'Edit'))),
    editing && h('p.help', 'Tap an action to change it.'),
    tiles(
      !editing && [
        tile({ id: 'say', picture: 'message-square', name: 'Write in the chat', disabled: !running(), onclick: sayToAll }),
        tile({ id: 'save', picture: 'archive', name: 'Back up now', disabled: Boolean(busy) || ['starting', 'stopping'].includes(server.state), onclick: async (event) => {
          if (await act(event, async () => { await call('backup'); return !app.state.busy; })) notice('ok', 'Backup made.');
        } })],
      deck.map(mine),
      !editing && manhuntTiles(),
      editing && tile({ id: 'deck-new', picture: 'plus', name: 'New action', colour: 'empty', onclick: () => editButton(null) })));
}

function statusCard() {
  const { name, server, servers, computer, addresses, friends, paper } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const forFriends = friends?.phase !== 'off' && friends?.address;
  const address = forFriends || (addresses.lan[0] && `${addresses.lan[0]}${port}`);
  const { state } = server;
  return h('div.status', { className: `status ${state}` },
    h('button.which', { id: 'switch-server', disabled: servers.length < 2, onclick: () => go('servers') },
      h('h1', raw(name), servers.length > 1 && icon('chevron-down')),
      h('span.state', h('i.dot'), STATES[state], h('span.help', `Runs on ${computer} · ${paper.version}`))),
    statsRow(),
    h('div.row.power', powerTiles()),
    address && h('div.line', h('span.help', forFriends ? 'Address for friends' : 'Address at home'), copyable(address)));
}

function powerTiles() {
  const { server } = app.state;
  if (server.state !== 'running') return powerButtons();
  const ask = async (event, action, title, yes) => {
    const button = { currentTarget: event.currentTarget };
    const count = server.players.length;
    if (count && !(await confirmFirst({ title, text: count === 1 ? 'One player is on and will be disconnected.' : `${count} players are on and will be disconnected.`, yes, danger: true }))) return;
    act(button, () => call(action));
  };
  return [h('button.big', { id: 'restart', onclick: (event) => ask(event, 'restart', 'Restart the server?', 'Restart') }, 'Restart'),
    h('button.big', { id: 'stop', onclick: (event) => ask(event, 'stop', 'Stop the server?', 'Stop') }, 'Stop')];
}

/** In words, from the ticks a second. 20 is as fast as Minecraft goes. */
function speed(tps) {
  if (typeof tps !== 'number') return ['–', ''];
  return tps >= 19 ? ['Good', 'good'] : tps >= 15 ? ['A bit slow', 'slow'] : ['Lagging', 'bad'];
}

function statsRow() {
  const { server, settings, memoryMb } = app.state;
  const { tps, memory } = (running() && app.values.stats) || {};
  const one = (name, value, tone = '') => h('div', { className: tone }, h('span.help', name), h('b', value));
  return h('div.stats', { id: 'stats' },
    one('Players', running() ? `${server.players.length} of ${settings['max-players']}` : '–'),
    one('Speed', ...speed(tps)),
    one('Memory', memory ? `${Math.round((memory / 1024 / 1024 / memoryMb) * 100)}%` : '–'));
}

function manhuntTiles() {
  if (!app.state.worlds?.list.some((one) => one.kind === 'manhunt' && !one.removed)) return null;
  return [
    tile({ id: 'manhunt-start', picture: 'swords', name: 'Start Manhunt', note: 'Join with /manhunt join', disabled: !running(), onclick: (event) => press(event, 'manhunt', true) }),
    tile({ id: 'manhunt-stop', picture: 'flag', name: 'End Manhunt', disabled: !running(), onclick: (event) => press(event, 'manhunt', false) }),
  ];
}

/* ---- sheets: dialogs that come up from the bottom ---- */

function sheet(title, ...content) {
  const dialog = $('dialog');
  dialog.onclose = null;
  dialog.replaceChildren(h('div.head', h('h2', title), h('button.quiet', { title: 'Close', onclick: () => dialog.close() }, icon('x'))), ...content.flat(3).filter(Boolean));
  if (!dialog.open) dialog.showModal();
}

function sayToAll() {
  const input = h('input', { id: 'say-text', maxLength: 200, placeholder: 'Your text', autocomplete: 'off' });
  sheet('Write in the chat', h('form.stack', { onsubmit: (event) => {
    event.preventDefault();
    const text = input.value.trim();
    if (!text) return;
    $('dialog').close();
    act(null, async () => { await call('sayToAll', text); notice('ok', 'Sent.'); });
  } }, input, h('button.primary.big', 'Send')));
  input.focus();
}

/* ---- making an action of your own ---- */

/** Changes a copy; the server gets it with Save. */
function editButton(button) {
  const { deckSteps, deckMax, deckIcons, deckColours } = app.state;
  const edit = button ? structuredClone(button) : { id: '', name: '', icon: 'star', colour: 'green', steps: [{ do: 'say', value: '' }] };
  const first = (kind) => (kind.options ? kind.options[0][0] : kind.number ? kind.number[0] : '');
  const save = async (event, buttons) => {
    if (!(await act(event, async () => { await call('saveDeck', buttons); return true; }))) return;
    $('dialog').close();
    render();
  };
  const others = () => app.state.deck.filter((one) => one.id !== edit.id);
  const at = app.state.deck.findIndex((one) => one.id === edit.id);
  const move = (event, by) => {
    const all = others();
    all.splice(at + by, 0, edit);
    save(event, all);
  };
  const step = (one, i) => {
    const kind = deckSteps.find((each) => each.id === one.do);
    const set = (e) => { one.value = kind.number ? Number(e.target.value) : e.target.value; };
    return h('div.step',
      h('div.row', select({ id: `step-${i}`, value: one.do, options: deckSteps.map((each) => [each.id, each.name]), onchange: (e) => {
        one.do = e.target.value;
        one.value = first(deckSteps.find((each) => each.id === one.do));
        draw();
      } }), edit.steps.length > 1 && h('button.quiet', { title: 'Take out', onclick: () => { edit.steps.splice(i, 1); draw(); } }, icon('x'))),
      kind.options ? select({ id: `value-${i}`, value: one.value, options: kind.options, onchange: set })
        : h('input', { id: `value-${i}`, type: kind.number ? 'number' : 'text', min: kind.number?.[0], max: kind.number?.[1], maxLength: kind.text, value: one.value, autocomplete: 'off', autocapitalize: kind.id === 'command' ? 'off' : undefined,
          placeholder: kind.id === 'command' ? 'time set day' : kind.text ? 'Your text' : undefined, oninput: set }));
  };
  function draw() {
    sheet(button ? 'Change the action' : 'New action',
      h('div.row.look', h('span.sample', { className: `sample ${edit.colour}` }, icon(edit.icon)),
        h('input', { id: 'button-name', value: edit.name, maxLength: 24, placeholder: 'Name', 'aria-label': 'Name', autocomplete: 'off', oninput: (e) => { edit.name = e.target.value; } })),
      h('div.row.swatches', deckColours.map((one) => h('button.swatch', { className: `swatch ${one}`, 'aria-label': one, 'aria-pressed': String(one === edit.colour), onclick: () => { edit.colour = one; draw(); } }))),
      h('div.icons', deckIcons.map((one) => h('button', { 'aria-label': one, 'aria-pressed': String(one === edit.icon), onclick: () => { edit.icon = one; draw(); } }, icon(one)))),
      h('h3', 'What it does, one after the other'),
      edit.steps.map(step),
      edit.steps.length < deckMax && h('button', { id: 'add-step', onclick: () => { edit.steps.push({ do: 'sky', value: 'morning' }); draw(); } }, icon('plus'), h('span', 'And then…')),
      h('div.row.end',
        button && [
          h('button.danger', { id: 'delete-button', onclick: (event) => save(event, others()) }, 'Delete'),
          at > 0 && h('button', { title: 'Move forward', onclick: (event) => move(event, -1) }, icon('arrow-left')),
          at < app.state.deck.length - 1 && h('button', { title: 'Move back', onclick: (event) => move(event, 1) }, icon('arrow-right'))],
        h('button.primary', { id: 'save-button', onclick: (event) => {
          const all = others();
          all.splice(button ? at : all.length, 0, edit);
          save(event, all);
        } }, 'Save')));
  }
  draw();
}
