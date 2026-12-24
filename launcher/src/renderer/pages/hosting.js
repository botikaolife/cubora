'use strict';

/* For servers at a hosting provider. */

function hostingPage() {
  return h('section', head('Cubora at a hosting provider', h('button', { id: 'back', onclick: () => go(startPage()) }, 'Back')),
    h('p.lead', 'This works at every provider that lets you use Paper and upload your own plugins.'),
    h('div.panel', h('ol.steps',
      h('li', h('button.primary', { id: 'save-plugin', onclick: (event) => act(event, async () => { const file = await call('savePlugin'); if (file) notice('ok', `Saved to ${file}`); }) }, 'Save the plugin file')),
      h('li', 'In the panel of your provider choose ', h('b', 'Paper'), ' as the server software, version 1.20.1 or newer.'),
      h('li', 'Open the file manager, go into the ', h('b', 'plugins'), ' folder and upload ', h('code', 'minecord.jar'), '.'),
      h('li', 'Restart the server. Join it and type ', h('code', '/setup'), ' to choose your features. You must be an operator: type ', h('code', 'op YourName'), ' in the console of the panel.'),
      h('li', 'For the Discord bot, open ', h('code', 'plugins/Minecord/config.yml'), ' in the file manager, put your bot token after ', h('code', 'token:'), ' and restart. You make a bot in the ', link('discordApps', 'Discord Developer Portal'), '. On its Bot page switch on Server Members Intent and Message Content Intent.'))),
    h('div.panel', h('h2', 'No server yet?'),
      h('p.help', 'These let you upload your own plugin, according to their own pages in December 2026. We have not tried them, and their offers change. On a free plan the bot is only online while your server is, and a server with little memory may be too small.'),
      [[true, 'Free'], [false, 'Paid']].map(([free, title]) => [h('h2', title),
        h('ul.plain', app.state.hosts.filter((host) => host.free === free).map((host) => h('li', link(`host-${host.id}`, host.name), h('span.help', host.note))))])));
}
