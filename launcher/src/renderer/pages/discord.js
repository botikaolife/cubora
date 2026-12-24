'use strict';

/* The Discord bot of a server. */

function discordPage() {
  const { bot, server } = app.state;
  if (!bot) {
    return h('section', head('Discord bot'),
      h('div.panel', h('p', 'The bot connects your server with your Discord: chat in both directions, moderation, tickets, giveaways and more. It is online while the server is on.'),
        botSteps(app.values.token || '', (token) => { app.values.token = token; }),
        h('div.row', h('button.primary', {
          onclick: (event) => act(event, async () => {
            const result = await call('connectBot', app.values.token);
            app.values.token = '';
            app.values.missing = result.missing;
            notice('ok', `Connected to ${result.bot.name}.${result.restart ? ' Restart the server to bring it online.' : ''}`);
            render();
          }),
        }, 'Connect'))));
  }
  const missing = app.values.missing || [];
  return h('section', head('Discord bot'),
    missing.length > 0 && h('div.panel.warn', h('h2', 'One thing is missing'), h('p', `Switch on ${missing.join(' and ')} on the `, link('botPage', 'Bot page'), ' and save. The bot can not start without it.')),
    h('div.panel', h('h2', bot.name), h('p.help', server.state === 'running' ? 'The bot runs inside your server.' : 'The bot comes online when you start the server.'),
      h('ol.steps',
        h('li', h('button.primary', { onclick: (event) => act(event, () => call('openLink', 'invite')) }, 'Invite the bot to your Discord'), h('span.help', 'You need the right to manage that Discord server.')),
        h('li', 'Start the server, then type ', h('code', '/setup'), ' in your Discord. The bot makes the channels and roles it needs.'),
        h('li', 'Type ', h('code', '/bridge'), ' to choose the channel that shares its chat with Minecraft.')),
      h('div.row',
        h('button', {
          onclick: (event) => act(event, async () => {
            const result = await call('checkBot');
            app.values.missing = result.missing;
            if (!result.missing.length) notice('ok', 'Discord accepts the bot, and everything it needs is switched on.');
            render();
          }),
        }, 'Check the bot'),
        h('button', {
          onclick: async (event) => {
            if (await confirmFirst({ title: 'Disconnect the bot?', text: 'The launcher forgets the token. The bot stays in your Discord, but offline.', yes: 'Disconnect', danger: true })) act(event, () => call('forgetBot'));
          },
        }, 'Disconnect'))));
}
