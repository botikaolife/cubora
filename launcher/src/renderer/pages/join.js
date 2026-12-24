'use strict';

/* How friends reach the server. */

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
