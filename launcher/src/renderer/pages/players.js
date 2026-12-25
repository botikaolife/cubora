'use strict';

/* Who may join, who is an operator, who is banned. */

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

/** The face of the name being typed, once the typing pauses, so that a wrong spelling shows. */
function typedHead() {
  const seen = app.values.friendSeen;
  return seen && seen === app.values.friend?.trim() && playerHead(seen);
}

function friendTyped(value) {
  app.values.friend = value;
  clearTimeout(app.typingTimer);
  app.typingTimer = setTimeout(() => {
    const name = value.trim();
    app.values.friendSeen = /^\w{3,16}$/.test(name) ? name : '';
    if (app.page === 'players') render();
  }, 700);
}

/** The code stays here until it is closed: it is shown only once. */
function showCode(name, code) {
  const dialog = $('dialog');
  return new Promise((resolve) => {
    dialog.replaceChildren(h('h2', `Code for ${name}`),
      h('p', copyable(code)),
      h('p', `Send it only to ${name}. When they join, they type it in the chat instead of a password and choose a new one. It works once, for an hour.`),
      h('div.row.end', h('button.primary', { onclick: () => dialog.close() }, 'Done')));
    dialog.onclose = () => resolve();
    dialog.showModal();
  });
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
  const passwords = settings['online-mode'] === 'false' && passwordLoginOn();
  const giveCode = async (event, name) => {
    const code = await act(event, () => call('passwordCode', name));
    if (code) await showCode(name, code);
  };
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
        passwords && !out && h('button.small', { title: 'For a first password of an operator, or a forgotten one', disabled: server.state !== 'running', onclick: (event) => giveCode(event, name) }, 'Password code'),
        on && button('kick', name, 'Kick'),
        out ? button('pardon', name, 'Unban') : button('ban', name, 'Ban', `Ban ${name}?`)));
  };
  const add = (event) => {
    event.preventDefault();
    const input = $('friend');
    act(null, async () => {
      const answer = await call('player', 'allow', input.value.trim());
      app.values.friend = app.values.friendSeen = '';
      $('friend').value = '';
      notice('ok', server.state === 'running' ? 'Added.' : answer);
    });
  };
  const ordered = [...everyone].sort((a, b) => online.has(b.toLowerCase()) - online.has(a.toLowerCase()));
  return h('section', head('Players', !app.phone && server.state === 'running' && server.players.length > 0 && h('button', { id: 'open-shout', onclick: () => go('sounds') }, 'Say something to them')),
    h('div.panel', h('div.line', h('div', h('h2', 'Only people I allow can join'), h('p.help', closed ? 'Operators can always join.' : 'Off: anyone who knows the address can join, whatever the switches below say.')),
      toggle({ id: 'whitelist-on', checked: closed, label: 'Only allowed people can join',
        onchange: (event) => act(null, () => call('saveSettings', { 'white-list': event.target.checked })) })),
    h('form.row', { onsubmit: add }, typedHead(), h('input', { id: 'friend', placeholder: "A friend's Minecraft name", maxLength: 17, value: app.values.friend || '', oninput: (e) => friendTyped(e.target.value) }), h('button', 'Add'))),
    passwords && h('p.hint', 'Everyone logs in with their own password. Operators need a code for their first one, and so does who forgot theirs: ', h('b', 'Password code'), server.state === 'running' ? '.' : ', once the server is on.'),
    h('div.panel', ordered.length ? h('ul.people', ordered.map(row)) : h('p.help', 'Nobody yet. Add your friends by their Minecraft name.')));
}
