'use strict';

/* How friends reach the server. */

/** Notices quietly when an address was deleted on the website. Asked at most once a minute. */
function checkAddress() {
  if (app.state.friends?.known) call('checkAddress').catch(() => {});
}

/** What is in the playit.gg account, for the list on this page. */
async function readTunnels() {
  if (!app.state.friends?.known) return;
  try {
    app.values.tunnels = await call('playitTunnels');
    if (app.page === 'join') render();
  } catch { /* the page then links to the website */ }
}

const WHAT_IS_PLAYIT = 'playit.gg is a free service that carries your friends to this computer, so you need no router settings and your home address stays hidden. It gives out addresses: one for Java players and, if you want, one for phones and consoles.';

/** What to press at playit.gg, for someone who has never been there. */
function playitSteps() {
  const theirs = (text) => h('span.theirs.menu', text);
  return h('ol.steps', { id: 'playit-steps' },
    h('li', 'Your browser opens a page of playit.gg. Press ', theirs('Create account'), ', or ', theirs('Sign in'), ' if you have one.'),
    h('li', 'Enter any email address of yours and make up a password with at least 8 characters. It is free, and it does not have to be the address you use for Minecraft, Discord or Google.'),
    h('li', 'Press ', theirs('Continue'), ', then ', theirs('Add Agent'), '. The agent is this computer.'),
    h('li', 'Come back here. Whatever playit.gg shows after that, you do not need it: the launcher makes the address.'));
}

/** Phones and consoles in one click: switches them on and gets the address too, as far as that is still to do. */
function getBedrockButton() {
  const { bedrock, friends } = app.state;
  return h('button.primary.small', {
    id: 'get-bedrock', disabled: bedrock.coming, onclick: async (event) => {
      const wanted = bedrock.on || bedrock.waiting === true;
      if (friends.phase === 'off' && !(await act(event, async () => { await call('getAddress'); return true; }))) return;
      go('join');
      // The steps in the browser are at the top of that page; without them, the part about phones is what counts.
      if (friends.phase !== 'off') $('bedrock')?.scrollIntoView({ block: 'center' });
      if (!wanted) act(null, () => call('setBedrock', true)); // downloads for a while; the page shows how far it is
    },
  }, 'Get a Bedrock address');
}

/** What there is to do or to wait for until friends have an address. */
function friendsStatus() {
  const { friends } = app.state;
  const { phase, address, problem } = friends;
  const get = (text) => h('button.primary', { id: 'get-address', onclick: (event) => act(event, () => call('getAddress')) }, text);
  const parts = {
    off: () => [
      h('p', address ? 'It is closed. Your address stays the same.' : 'Get a free address that friends can use from anywhere.'),
      problem && h('p.problem', { role: 'alert' }, problem.text),
      h('div.row', get(address ? 'Open it to friends again' : 'Get an address')),
      !friends.known && fold('playit', 'What happens then? Four short steps, only once', playitSteps()),
    ],
    browser: () => [
      h('p', h('strong', 'Go on in your browser. The address then appears here by itself.')),
      playitSteps(),
      h('div.row', link('playitClaim', 'Open the page again'), h('button.small', { onclick: (event) => act(event, () => call('cancelPlayit')) }, 'Cancel')),
    ],
    connecting: () => [
      h('p.help', { role: 'status' }, address ? 'Connecting. This takes a few seconds.' : 'Your address is being made. This usually takes less than a minute.'),
      h('progress'),
    ],
    problem: () => [
      h('p.problem', { role: 'alert' }, problem.text),
      h('div.row', get('Try again'), problem.limit && app.page !== 'join' ? h('button', { onclick: () => go('join') }, 'Make room') : problem.link && link(problem.link, 'Open playit.gg')),
    ],
    waiting: () => [h('p.help', 'Friends can join with it when the server is on. It stays the same.')],
    on: () => [app.state.server.ready ? h('p.good', { role: 'status' }, 'Friends can join now.') : h('p.help', { role: 'status' }, 'The address works. Friends can join as soon as the server is ready.')],
  };
  return parts[phase]();
}

/** The one address for friends, with whatever is needed to get it. */
function friendsPanel() {
  const { friends, settings, paper } = app.state;
  const { phase, address, problem } = friends;
  const renew = async (event) => {
    const button = { currentTarget: event.currentTarget };
    if (address && !(await confirmFirst({ title: 'Make a new address?', text: `${address} stops working for good. Your friends need the new one.`, yes: 'Make a new address' }))) return;
    act(button, () => call('newAddress'));
  };
  return h('div.panel.friends', h('h2', 'Play with friends'),
    phase !== 'off' && address && copyable(address),
    friendsStatus(),
    address && phase !== 'off' && h('p.help', `Send it to them. In Minecraft ${paper.version} they choose Multiplayer, Add Server, and paste it.`),
    friends.shared && phase !== 'off' && h('p.help', 'Your servers share this address: it leads to the one that is on.'),
    phase !== 'off' && !problem?.limit && (settings['white-list'] === 'true'
      ? h('p.help', 'Only people you allow can join. ', h('button.link', { onclick: () => go('players') }, 'Allow your friends'))
      : h('p.hint.warn', 'Anyone who knows the address can join. ', h('button.link', { onclick: () => go('players') }, 'Let in only people you allow'))),
    friends.guest && h('p.hint.warn', 'You are a guest at playit.gg, so the address can get lost. ', link('playitSave', 'Make it a free account')),
    !['off', 'browser'].includes(phase) && !problem?.limit && h('p.help', 'Does it not work any more? ', h('button.link', { id: 'new-address', onclick: renew }, 'Make a new address')),
    h('p.help', WHAT_IS_PLAYIT));
}

/** The addresses in the account. A free one has room for four, and what older servers left there counts too. */
function tunnelsPanel() {
  const { friends } = app.state;
  if (!friends.known) return null;
  const full = friends.problem?.limit || friends.bedrock.limit;
  const { tunnels } = app.values;
  const open = full || Boolean(app.values.showTunnels);
  const remove = async (one, event) => {
    const button = { currentTarget: event.currentTarget };
    if (!(await confirmFirst({ title: 'Delete this address?', text: `${one.address || one.name} stops working for good.${one.servers.length ? ' Its servers get a new one.' : ''}`, yes: 'Delete', danger: true }))) return;
    await act(button, () => call('deleteTunnel', one.id));
    readTunnels();
  };
  return h('div.panel.lines', { id: 'tunnels', className: `panel lines ${full ? 'warn' : ''}` },
    full ? h('h2', 'Make room for a new address') : h('button.expand', { id: 'show-tunnels', 'aria-expanded': String(open), onclick: () => { app.values.showTunnels = !open; render(); } }, h('strong', 'Your addresses at playit.gg')),
    open && [
      h('p.help', 'A free playit.gg account has room for 4 addresses. Addresses of old servers stay there until you delete them.'),
      tunnels?.length > 0 ? tunnels.map((one) => h('div.line', h('div', h('strong', raw(one.address || one.name)),
        h('p.help', h('span', one.bedrock ? 'For phones and consoles. ' : ''), one.servers.length ? h('span', `Used by ${one.servers.join(', ')}`) : h('span', one.here ? 'Not used any more' : 'Not used by this launcher'))),
      h('button.small', { disabled: one.on, title: one.on ? 'Stop the server first' : '', onclick: (event) => remove(one, event) }, 'Delete')))
        : h('ol', h('li', 'Open ', link('playitTunnels', 'your addresses on playit.gg'), '.'), h('li', 'Open one that you do not need and delete it.'), h('li', 'Come back here and press Try again.')),
      h('div.row', link('playitTunnels', 'See them on playit.gg'))]);
}

/** Phones, consoles and Windows play Bedrock Edition. */
function bedrockPanel() {
  const { bedrock, addresses, server, settings, busy } = app.state;
  const running = server.state !== 'stopped';
  const lan = addresses.lan[0];
  const port = String(bedrock.port);
  const wanted = bedrock.coming || (bedrock.waiting ?? bedrock.on);
  const restart = (text) => h('div.hint.line', h('span', text), h('button.primary', { id: 'bedrock-restart', disabled: server.state !== 'running' || Boolean(busy), onclick: (event) => act(event, () => call('restart')) }, 'Restart to apply'));
  return h('div.panel.bedrock', { id: 'bedrock' },
    h('div.line', h('div', h('h2', 'Phones and consoles'), h('p.help', 'Minecraft on phones, tablets, consoles and in the Windows store is the Bedrock edition. This lets them join your server too.')),
      toggle({ id: 'bedrock-on', checked: wanted, disabled: bedrock.coming || (Boolean(busy) && !wanted), label: 'Let phones and consoles join', onchange: (event) => act(null, () => call('setBedrock', event.target.checked)).then(() => render()) })),
    bedrock.coming && [h('p', 'Two small programs are being downloaded, Geyser and Floodgate. They translate between the two editions.'), workLine()],
    running && bedrock.waiting === true && restart('Downloaded. It works after a restart of the server.'),
    running && bedrock.waiting === false && restart('It is switched off after a restart of the server.'),
    running && bedrock.restart && bedrock.waiting === null && restart('Saved. It works after a restart of the server.'),
    wanted && !bedrock.coming && [
      bedrockFromAnywhere(port),
      lan && h('p.help', 'On the same Wi-Fi: address ', h('code', lan), ', port ', h('code', port), '.'),
      settings['white-list'] === 'true' && h('p.hint', 'Only people you allow can join. On the Players page, add Bedrock players with a dot before their Xbox name, like .Steve.'),
      h('p.help', h('strong', 'Consoles: '), 'Xbox, PlayStation and Switch have no Add Server button, so they can not type an address.')]);
}

/** Bedrock players from elsewhere. playit.gg shows one text only on its website, so that is copied by hand, once. */
function bedrockFromAnywhere(port) {
  const { bedrock, friends, server } = app.state;
  const address = friends.bedrock.address;
  if (friends.phase === 'off') return h('div.row', h('span', 'For players outside your home:'), getBedrockButton());
  if (friends.phase === 'browser') return h('p.help', 'First finish the steps at playit.gg above. The address for phones is made after that.');
  if (bedrock.online && address && !app.values.bedrockAgain) {
    return [h('p', 'They choose Play, Servers, Add Server, and enter:'),
      h('div.row', 'Address ', copyable(address), ' Port ', copyable(port)),
      h('p.help', { role: 'status' }, server.state !== 'running' ? 'They can join when the server is on.'
        : bedrock.ready ? 'Connected to playit.gg.' : 'Waiting for Geyser. If this stays, the Console page says why.'),
      h('p.help', 'Does it not work? ', h('button.link', { onclick: () => { app.values.bedrockAgain = true; render(); } }, 'Copy the text from playit.gg again'))];
  }
  if (friends.bedrock.problem) {
    return [h('p.problem', { role: 'alert' }, friends.bedrock.problem),
      h('div.row', h('button', { onclick: (event) => act(event, () => call('getAddress')) }, 'Try again'), link('playitTunnels', 'Open playit.gg'))];
  }
  if (!friends.bedrock.made && !bedrock.online) return h('p.help', 'The address for phones is being made. This usually takes less than a minute.');
  const save = (event, action, ...args) => act(event, async () => {
    await call(action, ...args);
    app.values.bedrockPaste = '';
    app.values.bedrockAgain = false;
    app.values.byHand = false;
    notice('ok', server.state === 'stopped' ? 'Saved. Phones can join when the server is on.' : 'Saved. Restart the server to use it.');
    render();
  });
  return h('div.steps-box', h('h3', 'For players outside your home: one step on playit.gg, only once'),
    bedrock.stale && h('p.hint', 'The address for phones is new, so this is needed once more.'),
    h('ol.steps',
      h('li', 'Open the page of your address for phones.', h('div.row', h('button', { id: 'bedrock-page', onclick: (event) => act(event, () => call('openLink', 'playitBedrock')) }, 'Open the page'))),
      h('li', 'On that page press ', h('span.theirs.menu', 'Configuration help'), ', then the tab ', h('span.theirs.menu', 'Geyser'), ', then ', h('span.theirs.menu', 'Copy'), '. You do not need to read the text.'),
      h('li', 'Come back here and press this button. The launcher does the rest.', h('div.row', h('button.primary', { id: 'bedrock-paste-button', onclick: (event) => save(event, 'pasteBedrock') }, 'Paste the copied text')))),
    h('p.help', h('button.link', { id: 'by-hand', onclick: () => { app.values.byHand = !app.values.byHand; render(); } }, 'Paste it into a box instead')),
    app.values.byHand && [
      h('textarea', { id: 'bedrock-paste', rows: 4, spellcheck: false, 'aria-label': 'Settings copied from playit.gg', value: app.values.bedrockPaste || '', oninput: (e) => { app.values.bedrockPaste = e.target.value; } }),
      h('div.row', h('button', { onclick: (event) => save(event, 'connectBedrock', app.values.bedrockPaste || '') }, 'Use this text'))]);
}

function joinPage() {
  const { addresses, friends } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const open = Boolean(app.values.otherWays);
  return h('section', head('How friends join'),
    friendsPanel(),
    (friends.problem?.limit || friends.bedrock.limit) && tunnelsPanel(),
    bedrockPanel(),
    friends.phase !== 'off' && h('div.panel.line',
      h('div', h('h2', 'Close it to the internet'), h('p.help', 'Friends can no longer join from elsewhere. You keep the address for the next time.')),
      h('button', { onclick: (event) => act(event, () => call('dropAddress')) }, 'Close')),
    h('div.panel',
      h('button.expand', { id: 'other-ways', 'aria-expanded': String(open), onclick: () => { app.values.otherWays = !open; render(); } }, h('strong', 'Other ways to join')),
      open && [
        h('p', 'In your home, on the same Wi-Fi, this also works, and it is a little faster:'),
        addresses.lan.length ? h('div.row', addresses.lan.map((address) => copyable(address + port))) : h('p.help', 'This computer is not connected to a network.'),
        h('p.help', 'If it does not work, allow Java in the firewall of this computer. Windows asks about this at the first start.'),
        h('p', 'With your router, without playit.gg: forward TCP port ', copyable(String(addresses.port)), ' to this computer', addresses.lan[0] ? [' (', h('code', addresses.lan[0]), ')'] : '', '. Friends then enter your public address, which the router shows.'),
        h('p.help', 'Everyone who joins this way learns your public address, so only do this with people you trust. Some internet providers do not allow it.'),
      ]),
    !(friends.problem?.limit || friends.bedrock.limit) && tunnelsPanel(),
    friends.known && h('p.help', 'This computer is connected to your playit.gg account. ', link('playitTunnels', 'Open it'), ' · ',
      h('button.link', {
        onclick: async (event) => {
          if (await confirmFirst({ title: 'Disconnect from playit.gg?', text: 'The addresses of all your servers here are deleted. If you connect again they get new ones, and your friends need those.', yes: 'Disconnect', danger: true })) act(event, () => call('leavePlayit'));
        },
      }, 'Disconnect')));
}
