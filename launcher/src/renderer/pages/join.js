'use strict';

/* How friends reach the server. */

/** The one address for friends, with whatever is needed to get it. On the home page and on "How friends join". */
function friendsPanel() {
  const { friends, settings, paper } = app.state;
  const { phase, address, problem } = friends;
  const get = (text) => h('button.primary', { id: 'get-address', onclick: (event) => act(event, () => call('getAddress')) }, text);
  const parts = {
    off: () => [
      h('p', 'Get one address that works from anywhere. No router settings, and your home address stays hidden.'),
      problem && h('p.problem', { role: 'alert' }, problem.text),
      h('div.row', get(address ? 'Open it to friends again' : 'Get an address')),
      !friends.known && h('p.help', 'Your browser opens ', link('playit', 'playit.gg'), ', the free service that carries the connection. You sign in there and approve this computer, only this once.'),
    ],
    browser: () => [
      h('p', 'Your browser shows a page of playit.gg. Sign in there and approve this computer. The address then appears here.'),
      h('div.row', link('playitClaim', 'Open the page again'), h('button.small', { onclick: (event) => act(event, () => call('cancelPlayit')) }, 'Cancel')),
    ],
    connecting: () => [
      address && copyable(address),
      h('p.help', { role: 'status' }, address ? 'Connecting. This takes a few seconds.' : 'Your address is being made. This can take a minute.'),
    ],
    problem: () => [
      address && copyable(address),
      h('p.problem', { role: 'alert' }, problem.text),
      h('div.row', get('Try again'), problem.link && link(problem.link, 'Open playit.gg')),
    ],
    waiting: () => [copyable(address), h('p.help', 'Friends can join with it when the server is on. It stays the same.')],
    on: () => [copyable(address), h('p.good', { role: 'status' }, 'Friends can join now.')],
  };
  return h('div.panel.friends', h('h2', 'Play with friends'), parts[phase](),
    address && phase !== 'off' && h('p.help', `Send it to them. In Minecraft ${paper.version} they choose Multiplayer, Add Server, and paste it.`),
    phase !== 'off' && (settings['white-list'] === 'true'
      ? h('p.help', 'Only people you allow can join. ', h('button.link', { onclick: () => go('players') }, 'Allow your friends'))
      : h('p.hint.warn', 'Anyone who knows the address can join. ', h('button.link', { onclick: () => go('players') }, 'Let in only people you allow'))),
    friends.guest && h('p.hint.warn', 'You are a guest at playit.gg, so the address can get lost. ', link('playitSave', 'Make it a free account')));
}

/** Phones, consoles and Windows play Bedrock Edition. */
function bedrockPanel() {
  const { bedrock, friends, addresses, server, settings } = app.state;
  const running = server.state !== 'stopped';
  const off = running && h('p.help', 'Stop the server to change this.');
  const lan = addresses.lan[0];
  const top = h('div.line', h('div', h('h2', 'Phones and consoles'), h('p.help', 'Minecraft on phones, tablets, Windows and consoles is the Bedrock edition. This lets them join your server too.')),
    toggle({ id: 'bedrock-on', checked: bedrock.on, disabled: running, label: 'Let Bedrock players join', onchange: (event) => act(null, () => call('setBedrock', event.target.checked)).then(render) }));
  if (!bedrock.on) return h('div.panel.bedrock', top, off);
  const port = String(bedrock.port);
  const where = friends.bedrock.address;
  const internet = () => {
    if (bedrock.online && where) {
      return [h('p', 'Phones and Windows choose Play, Servers, Add Server, and enter:'),
        h('div.row', 'Address ', copyable(where), ' Port ', copyable(port)),
        h('p.help', { role: 'status' }, server.state !== 'running' ? 'They can join when the server is on.'
          : bedrock.ready ? 'Geyser is connected to playit.gg.' : 'Waiting for Geyser. If this stays, the Console page says why.')];
    }
    if (friends.phase === 'off') return h('p.help', 'For players outside your home, first get an address above.');
    return [
      h('p', 'For players outside your home, one more step, only once:'),
      h('ol', h('li', 'Open ', link('playitTunnels', 'your addresses on playit.gg'), ' and the one of type Minecraft Bedrock (NetherNet).'),
        h('li', 'Press Configuration help, choose Geyser, then Copy.'),
        h('li', 'Paste it here.')),
      friends.bedrock.problem && h('p.problem', { role: 'alert' }, friends.bedrock.problem),
      h('textarea', { id: 'bedrock-paste', rows: 4, spellcheck: false, 'aria-label': 'Settings copied from playit.gg', disabled: running, value: app.values.bedrockPaste || '', oninput: (e) => { app.values.bedrockPaste = e.target.value; } }),
      h('div.row', h('button', { disabled: running, onclick: async (event) => {
        await act(event, async () => { await call('connectBedrock', app.values.bedrockPaste || ''); app.values.bedrockPaste = ''; notice('ok', 'Saved. Start the server.'); });
      } }, 'Use these settings')),
    ];
  };
  return h('div.panel.bedrock', top, off,
    internet(),
    lan && !bedrock.online && h('p.help', 'On the same Wi-Fi: address ', h('code', lan), ', port ', h('code', port), '.'),
    settings['white-list'] === 'true' && h('p.hint', 'Only people you allow can join. On the Players page, add Bedrock players with a dot before their Xbox name, like .Steve.'),
    h('p.help', h('strong', 'Consoles: '), 'Xbox, PlayStation and Switch have no Add Server button, so they can not type this address. The launcher does not set up a way around that yet.'));
}

function joinPage() {
  const { addresses, friends } = app.state;
  const port = addresses.port === 25565 ? '' : `:${addresses.port}`;
  const open = Boolean(app.values.otherWays);
  return h('section', head('How friends join'),
    friendsPanel(),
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
    friends.known && h('p.help', 'This computer is connected to your playit.gg account. ', link('playitTunnels', 'Open it'), ' · ',
      h('button.link', {
        onclick: async (event) => {
          if (await confirmFirst({ title: 'Disconnect from playit.gg?', text: 'All your servers lose their address on this computer. If you connect again they get new ones, and your friends need those.', yes: 'Disconnect', danger: true })) act(event, () => call('leavePlayit'));
        },
      }, 'Disconnect')));
}
